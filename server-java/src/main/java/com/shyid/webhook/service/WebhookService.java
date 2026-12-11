package com.shyid.webhook.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.shyid.common.crypto.AesGcmUtil;
import com.shyid.common.error.ApiException;
import com.shyid.vip.mapper.OutboxMapper;
import com.shyid.vip.model.OutboxEvent;
import com.shyid.webhook.mapper.AppWebhookMapper;
import com.shyid.webhook.mapper.WebhookDeliveryMapper;
import com.shyid.webhook.model.AppWebhook;
import com.shyid.webhook.model.WebhookDelivery;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Webhook fan-out (design 5.5). Outbox events create PENDING deliveries for
 * enabled subscribers; a deliverer POSTs with HMAC-SHA256 signatures, no
 * redirects, bounded retries and a dead-letter status.
 */
@Service
public class WebhookService {

    private static final Logger log = LoggerFactory.getLogger(WebhookService.class);
    private static final Set<String> ALLOWED_EVENTS = Set.of(
            "user.created", "user.disabled", "user.deleted", "vip.changed",
            "app_membership.changed", "payment.paid");
    private static final int MAX_ATTEMPTS = 5;
    private static final Duration[] BACKOFF = {
            Duration.ofMinutes(1), Duration.ofMinutes(5), Duration.ofMinutes(30),
            Duration.ofHours(2), Duration.ofHours(8)
    };

    private final AppWebhookMapper webhookMapper;
    private final WebhookDeliveryMapper deliveryMapper;
    private final OutboxMapper outboxMapper;
    private final AesGcmUtil aesGcm;

    public WebhookService(AppWebhookMapper webhookMapper,
                          WebhookDeliveryMapper deliveryMapper,
                          OutboxMapper outboxMapper,
                          AesGcmUtil aesGcm) {
        this.webhookMapper = webhookMapper;
        this.deliveryMapper = deliveryMapper;
        this.outboxMapper = outboxMapper;
        this.aesGcm = aesGcm;
    }

    // ---------- admin CRUD ----------

    @Transactional
    public String createWebhook(String appId, String url, List<String> events) {
        validateUrl(url);
        validateEvents(events);
        String secret = UUID.randomUUID().toString().replace("-", "");
        AppWebhook webhook = new AppWebhook();
        webhook.setAppId(appId);
        webhook.setUrl(url.trim());
        webhook.setSecretCipher(aesGcm.encrypt(secret));
        webhook.setEvents(String.join(",", events));
        webhook.setEnabled(true);
        webhook.setCreatedAt(Instant.now());
        webhookMapper.insert(webhook);
        return secret;
    }

    public List<AppWebhook> listWebhooks(String appId) {
        return webhookMapper.selectList(new QueryWrapper<AppWebhook>()
                .eq("app_id", appId).orderByDesc("created_at"));
    }

    @Transactional
    public void setEnabled(String appId, long webhookId, boolean enabled) {
        AppWebhook webhook = requireOwned(appId, webhookId);
        webhook.setEnabled(enabled);
        webhookMapper.updateById(webhook);
    }

    @Transactional
    public void deleteWebhook(String appId, long webhookId) {
        AppWebhook webhook = requireOwned(appId, webhookId);
        webhookMapper.deleteById(webhook.getId());
        deliveryMapper.delete(new QueryWrapper<WebhookDelivery>()
                .eq("webhook_id", webhookId));
    }

    public List<WebhookDelivery> listDeliveries(String appId, long webhookId) {
        requireOwned(appId, webhookId);
        return deliveryMapper.selectList(new QueryWrapper<WebhookDelivery>()
                .eq("webhook_id", webhookId).orderByDesc("created_at"));
    }

    private AppWebhook requireOwned(String appId, long webhookId) {
        AppWebhook webhook = webhookMapper.selectById(webhookId);
        if (webhook == null || !webhook.getAppId().equals(appId)) {
            throw new ApiException(HttpStatus.NOT_FOUND, "webhook_not_found", "没有找到这个 Webhook");
        }
        return webhook;
    }

    private void validateUrl(String url) {
        try {
            SsrfGuard.check(url);
        } catch (IllegalArgumentException ex) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "webhook_url_invalid", ex.getMessage());
        }
    }

    private void validateEvents(List<String> events) {
        if (events == null || events.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "webhook_events_required",
                    "至少选择一个事件。");
        }
        for (String event : events) {
            if (!ALLOWED_EVENTS.contains(event.trim())) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "webhook_event_unknown",
                        "不支持的事件类型：" + event);
            }
        }
    }

    // ---------- fan-out + delivery ----------

    /**
     * Called by the outbox relay inside its transaction: creates PENDING
     * deliveries for every enabled subscriber of this event type, then marks
     * the outbox row PUBLISHED. Consumers dedupe on event_id.
     */
    @Transactional
    public void fanOutAndPublish(OutboxEvent event) {
        try {
            List<AppWebhook> subscribers =
                    webhookMapper.findEnabledSubscribers(event.getEventType());
            Instant now = Instant.now();
            for (AppWebhook webhook : subscribers) {
                WebhookDelivery delivery = new WebhookDelivery();
                delivery.setWebhookId(webhook.getId());
                delivery.setEventId(event.getEventId());
                delivery.setEventType(event.getEventType());
                delivery.setPayload(event.getPayload());
                delivery.setStatus("PENDING");
                delivery.setNextRetryAt(now);
                delivery.setCreatedAt(now);
                deliveryMapper.insert(delivery);
            }
        } catch (RuntimeException ex) {
            log.error("Webhook fan-out failed for event {}", event.getEventId(), ex);
        }
        outboxMapper.markPublished(event.getId());
    }

    /** One delivery pass; called from the scheduler. Returns attempts made. */
    @Transactional
    public int deliverDue() {
        List<WebhookDelivery> due = deliveryMapper.lockDue(Instant.now(), 50);
        int delivered = 0;
        for (WebhookDelivery delivery : due) {
            AppWebhook webhook = webhookMapper.selectById(delivery.getWebhookId());
            if (webhook == null || !webhook.isEnabled()) {
                delivery.setStatus("DEAD");
                delivery.setLastError("webhook disabled or removed");
                deliveryMapper.updateById(delivery);
                continue;
            }
            delivered++;
            attemptDelivery(webhook, delivery);
        }
        return delivered;
    }

    private void attemptDelivery(AppWebhook webhook, WebhookDelivery delivery) {
        Instant now = Instant.now();
        int attempt = delivery.getAttempts() + 1;
        delivery.setAttempts(attempt);
        try {
            URI uri = SsrfGuard.check(webhook.getUrl());
            String body = delivery.getPayload() == null ? "{}" : delivery.getPayload();
            String timestamp = String.valueOf(now.getEpochSecond());
            String signature = hmacSha256Hex(aesGcm.decrypt(webhook.getSecretCipher()),
                    timestamp + "." + body);

            HttpURLConnection connection = (HttpURLConnection) uri.toURL().openConnection();
            connection.setRequestMethod("POST");
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(5000);
            connection.setReadTimeout(5000);
            connection.setDoOutput(true);
            connection.setRequestProperty("Content-Type", "application/json");
            connection.setRequestProperty("X-ShyID-Event", delivery.getEventType());
            connection.setRequestProperty("X-ShyID-Delivery", delivery.getEventId());
            connection.setRequestProperty("X-ShyID-Timestamp", timestamp);
            connection.setRequestProperty("X-ShyID-Signature", "t=" + timestamp + ",v1=" + signature);
            connection.getOutputStream().write(body.getBytes(StandardCharsets.UTF_8));
            int status = connection.getResponseCode();
            connection.disconnect();
            delivery.setResponseStatus(status);
            if (status >= 200 && status < 300) {
                delivery.setStatus("SUCCESS");
            } else {
                failAttempt(delivery, now, "HTTP " + status);
            }
        } catch (Exception ex) {
            failAttempt(delivery, now, ex.getClass().getSimpleName() + ": " + ex.getMessage());
        }
        deliveryMapper.updateById(delivery);
    }

    private void failAttempt(WebhookDelivery delivery, Instant now, String error) {
        delivery.setLastError(error);
        if (delivery.getAttempts() >= MAX_ATTEMPTS) {
            delivery.setStatus("DEAD");
            log.error("Webhook delivery dead-lettered deliveryId={} webhook={} error={}",
                    delivery.getId(), delivery.getWebhookId(), error);
        } else {
            int index = Math.min(delivery.getAttempts() - 1, BACKOFF.length - 1);
            delivery.setNextRetryAt(now.plus(BACKOFF[index]));
        }
    }

    private static String hmacSha256Hex(String secret, String value) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(value.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception ex) {
            throw new IllegalStateException("HMAC computation failed", ex);
        }
    }
}
