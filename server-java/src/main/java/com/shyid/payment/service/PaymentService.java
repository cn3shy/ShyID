package com.shyid.payment.service;

import com.shyid.common.error.ApiException;
import com.shyid.common.ratelimit.RateLimitService;
import com.shyid.payment.dto.OrderCreatedResponse;
import com.shyid.payment.dto.VipOrderRequest;
import com.shyid.payment.mapper.PaymentCallbackMapper;
import com.shyid.payment.mapper.PaymentOrderMapper;
import com.shyid.payment.mapper.PaymentRefundMapper;
import com.shyid.payment.model.PaymentCallback;
import com.shyid.payment.model.PaymentOrder;
import com.shyid.payment.model.PaymentRefund;
import com.shyid.payment.provider.PaymentProvider;
import com.shyid.vip.model.OutboxEvent;
import com.shyid.vip.model.VipPlan;
import com.shyid.vip.model.VipSubscription;
import com.shyid.vip.mapper.OutboxMapper;
import com.shyid.vip.mapper.VipSubscriptionMapper;
import com.shyid.vip.mapper.VipPlanMapper;
import com.shyid.app.mapper.AppMembershipMapper;
import com.shyid.app.model.AppMembership;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.shyid.common.audit.AuditService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;

/**
 * Payment orchestration (design 7.3). Amounts come from server-side orders
 * only; every callback is stored verbatim; money transitions follow the order
 * state machine, including CLOSED → PAID reopen and refund re-judgement.
 */
@Service
public class PaymentService {

    private static final Logger log = LoggerFactory.getLogger(PaymentService.class);
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final int ORDER_RATE_LIMIT_PER_MINUTE = 10;

    private final List<PaymentProvider> providers;
    private final PaymentOrderMapper orderMapper;
    private final PaymentRefundMapper refundMapper;
    private final PaymentCallbackMapper callbackMapper;
    private final VipSubscriptionMapper subscriptionMapper;
    private final com.shyid.vip.mapper.VipPlanMapper planMapper;
    private final AppMembershipMapper membershipMapper;
    private final OutboxMapper outboxMapper;
    private final RateLimitService rateLimitService;
    private final AuditService auditService;
    private final JsonMapper jsonMapper = new JsonMapper();

    public PaymentService(List<PaymentProvider> providers,
                          PaymentOrderMapper orderMapper,
                          PaymentRefundMapper refundMapper,
                          PaymentCallbackMapper callbackMapper,
                          VipSubscriptionMapper subscriptionMapper,
                          VipPlanMapper planMapper,
                          AppMembershipMapper membershipMapper,
                          OutboxMapper outboxMapper,
                          RateLimitService rateLimitService,
                          AuditService auditService) {
        this.providers = providers;
        this.orderMapper = orderMapper;
        this.refundMapper = refundMapper;
        this.callbackMapper = callbackMapper;
        this.subscriptionMapper = subscriptionMapper;
        this.planMapper = planMapper;
        this.membershipMapper = membershipMapper;
        this.outboxMapper = outboxMapper;
        this.rateLimitService = rateLimitService;
        this.auditService = auditService;
    }

    private PaymentProvider provider(String channel) {
        return providers.stream()
                .filter(p -> p.channel().equals(channel) && p.isConfigured())
                .findFirst()
                .orElse(null);
    }

    public List<String> availableChannels() {
        return providers.stream().filter(PaymentProvider::isConfigured)
                .map(PaymentProvider::channel).toList();
    }

    // ---------- order creation ----------

    @Transactional
    public OrderCreatedResponse createOrder(String userId, VipOrderRequest request) {
        if (!rateLimitService.tryAcquire("vip-order", userId, ORDER_RATE_LIMIT_PER_MINUTE,
                Duration.ofMinutes(1))) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "too_many_requests",
                    "下单太频繁，请稍后再试。");
        }
        VipPlan plan = planMapper.selectById(request.planId());
        if (plan == null || !plan.isActive() || plan.getPriceCents() <= 0) {
            throw new ApiException(HttpStatus.NOT_FOUND, "plan_not_purchasable",
                    "套餐不存在或不可购买。");
        }
        PaymentProvider provider = provider(request.channel());
        if (provider == null) {
            throw new ApiException(HttpStatus.CONFLICT, "channel_unavailable",
                    "支付渠道未配置，暂不可用。");
        }
        // Purchase rules (design 7.3 默认): same plan ACTIVE extends; a
        // different ACTIVE plan refuses the order (upgrade is admin-handled).
        VipSubscription active = subscriptionMapper.lockActiveByUser(userId);
        if (active != null && !active.getPlanId().equals(plan.getId())) {
            throw new ApiException(HttpStatus.CONFLICT, "active_subscription_conflict",
                    "当前已有其他 Shine 套餐，升级请联系站长处理。");
        }

        Instant now = Instant.now();
        PaymentOrder order = new PaymentOrder();
        order.setId(UUID.randomUUID().toString());
        order.setOrderNo(nextOrderNo(now));
        order.setUserId(userId);
        order.setPlanId(plan.getId());
        order.setAmountCents(plan.getPriceCents());
        order.setCurrency(plan.getCurrency());
        order.setChannel(provider.channel());
        order.setStatus("CREATED");
        order.setCreatedAt(now);
        order.setUpdatedAt(now);
        orderMapper.insert(order);

        String payParams = provider.createPayment(order, plan);
        auditService.record(userId, "payment.order_created", "PAYMENT_ORDER", order.getId(),
                java.util.Map.of("planId", plan.getId(), "channel", provider.channel(),
                        "amountCents", order.getAmountCents()), null);
        return new OrderCreatedResponse(order.getId(), order.getOrderNo(), order.getAmountCents(),
                order.getCurrency(), provider.channel(), payParams);
    }

    private static String nextOrderNo(Instant now) {
        String stamp = now.toString().replaceAll("\\D", "").substring(0, 14);
        byte[] bytes = new byte[6];
        RANDOM.nextBytes(bytes);
        return "SHY" + stamp + Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    public List<PaymentOrder> myOrders(String userId) {
        return orderMapper.selectList(new QueryWrapper<PaymentOrder>()
                .eq("user_id", userId).orderByDesc("created_at"));
    }

    public com.shyid.common.web.PageResponse<PaymentOrder> listOrders(String userId, String status,
                                                                      int page, int pageSize) {
        int safePage = Math.max(1, page);
        int safeSize = Math.min(Math.max(1, pageSize), 200);
        QueryWrapper<PaymentOrder> query = new QueryWrapper<PaymentOrder>()
                .orderByDesc("created_at").orderByDesc("id");
        if (userId != null && !userId.isBlank()) {
            query.eq("user_id", userId.trim());
        }
        if (status != null && !status.isBlank()) {
            query.eq("status", status.trim());
        }
        Page<PaymentOrder> result = orderMapper.selectPage(new Page<>(safePage, safeSize), query);
        return new com.shyid.common.web.PageResponse<>(result.getRecords(), result.getTotal(),
                safePage, safeSize);
    }

    // ---------- callbacks ----------

    /** Single notify entry: PAY and REFUND bodies route by provider classify. */
    @Transactional
    public String handleNotify(String channel, String body) {
        PaymentProvider provider = provider(channel);
        if (provider == null) {
            recordCallback(channel, "PAY", null, body, "FAILED", "channel not configured",
                    Instant.now());
            throw new ApiException(HttpStatus.NOT_FOUND, "channel_not_found", "渠道不存在。");
        }
        String type = provider.classifyCallback(body);
        return "REFUND".equals(type)
                ? handleRefundCallback(channel, body)
                : handleCallback(channel, body);
    }

    /**
     * Handles a channel callback: verify → store raw → idempotent state
     * transition. Always answers 200 once the raw body is recorded so the
     * channel stops retrying; verification failures are recorded as FAILED.
     */
    @Transactional
    public String handleCallback(String channel, String body) {
        PaymentProvider provider = provider(channel);
        Instant now = Instant.now();
        if (provider == null) {
            recordCallback(channel, "PAY", null, body, "FAILED", "channel not configured", now);
            throw new ApiException(HttpStatus.NOT_FOUND, "channel_not_found", "渠道不存在。");
        }
        PaymentProvider.ParsedCallback parsed;
        try {
            parsed = provider.parsePaymentCallback(body);
        } catch (Exception ex) {
            recordCallback(channel, "PAY", null, body, "FAILED", ex.getMessage(), now);
            auditService.record(null, "payment.callback_invalid", "PAYMENT_ORDER", null,
                    java.util.Map.of("channel", channel), null);
            return acknowledge();
        }
        recordCallback(channel, "PAY", parsed.channelTradeNo(), body, "HANDLED", null, now);

        PaymentOrder order = parsed.orderNo() == null ? null : orderMapper.findByOrderNo(parsed.orderNo());
        if (order == null) {
            log.error("Payment callback for unknown orderNo={} channel={}", parsed.orderNo(), channel);
            auditService.record(null, "payment.callback_unknown_order", "PAYMENT_ORDER",
                    parsed.orderNo(), null, null);
            return acknowledge();
        }
        if (!parsed.success()) {
            return acknowledge();
        }
        if (parsed.amountCents() == null || parsed.amountCents() != order.getAmountCents()
                || (parsed.currency() != null && !parsed.currency().equals(order.getCurrency()))) {
            log.error("Payment callback amount mismatch order={} expected={} got={}",
                    order.getId(), order.getAmountCents(), parsed.amountCents());
            auditService.record(null, "payment.callback_amount_mismatch", "PAYMENT_ORDER",
                    order.getId(), java.util.Map.of("got", String.valueOf(parsed.amountCents())),
                    null);
            return acknowledge();
        }
        applyPayment(provider, order, parsed, now);
        return acknowledge();
    }

    private void applyPayment(PaymentProvider provider, PaymentOrder order,
                              PaymentProvider.ParsedCallback parsed, Instant now) {
        PaymentOrder locked = orderMapper.lockById(order.getId());
        if ("PAID".equals(locked.getStatus()) || "REFUNDING".equals(locked.getStatus())
                || "PARTIALLY_REFUNDED".equals(locked.getStatus())
                || "REFUNDED".equals(locked.getStatus())) {
            return; // duplicate callback, idempotent
        }
        boolean reopen = "CLOSED".equals(locked.getStatus());
        locked.setChannelTradeNo(parsed.channelTradeNo());
        locked.setStatus("PAID");
        locked.setPaidAt(now);
        locked.setUpdatedAt(now);
        orderMapper.updateById(locked);
        if (reopen) {
            auditService.record(null, "payment.order_reopened", "PAYMENT_ORDER",
                    locked.getId(), null, null);
        }
        fulfillSubscription(locked, now);
        publishOutbox(locked.getUserId(), "payment.paid",
                java.util.Map.of("orderId", locked.getId(), "orderNo", locked.getOrderNo(),
                        "amountCents", locked.getAmountCents(), "planId", locked.getPlanId()),
                now);
    }

    /**
     * Subscription settlement inside the payment transaction. The ACTIVE
     * state is re-checked at settlement time (design 7.3 到账竞态兜底):
     * same plan extends, none creates, a different plan triggers an automatic
     * full refund of this order plus a difference alarm.
     */
    private void fulfillSubscription(PaymentOrder order, Instant now) {
        VipPlan plan = planMapper.selectById(order.getPlanId());
        if (plan == null) {
            log.error("Paid order {} references missing plan {}", order.getId(), order.getPlanId());
            return;
        }
        long days = plan.getDurationDays();
        VipSubscription active = subscriptionMapper.lockActiveByUser(order.getUserId());
        if (active == null) {
            VipSubscription created = new VipSubscription();
            created.setUserId(order.getUserId());
            created.setPlanId(plan.getId());
            created.setStatus("ACTIVE");
            created.setSource("PAYMENT");
            created.setStartedAt(now);
            created.setExpiresAt(now.plusSeconds(days * 24L * 3600));
            created.setCreatedAt(now);
            created.setUpdatedAt(now);
            subscriptionMapper.insert(created);
        } else if (active.getPlanId().equals(plan.getId())) {
            active.setExpiresAt(active.getExpiresAt().plusSeconds(days * 24L * 3600));
            active.setUpdatedAt(now);
            subscriptionMapper.updateById(active);
        } else {
            // Paid for a plan that no longer matches the user's subscription:
            // auto full refund, never leave the money settled (design 7.3).
            log.error("Subscription conflict at settlement order={} user={} paid={} active={}",
                    order.getId(), order.getUserId(), plan.getId(), active.getPlanId());
            auditService.record(null, "payment.subscription_conflict", "PAYMENT_ORDER",
                    order.getId(), java.util.Map.of("activePlan", active.getPlanId()), null);
            autoFullRefund(provider(order.getChannel()), order, plan, now);
            return;
        }
        publishOutbox(order.getUserId(), "vip.changed",
                java.util.Map.of("userId", order.getUserId(), "planId", plan.getId(),
                        "status", "ACTIVE", "source", "PAYMENT"), now);
    }

    private void autoFullRefund(PaymentProvider provider, PaymentOrder order, VipPlan plan,
                                Instant now) {
        if (provider == null) {
            return;
        }
        PaymentRefund refund = newRefund(order, order.getAmountCents(), "自动退款：到账时套餐冲突", now);
        try {
            refund.setChannelRefundNo(provider.submitRefund(order, refund, plan));
            refundMapper.updateById(refund);
        } catch (Exception ex) {
            refund.setStatus("FAILED");
            refund.setUpdatedAt(now);
            refundMapper.updateById(refund);
            log.error("Auto refund submission failed order={}", order.getId(), ex);
        }
        PaymentOrder locked = orderMapper.lockById(order.getId());
        locked.setStatus("REFUNDING");
        locked.setUpdatedAt(now);
        orderMapper.updateById(locked);
    }

    private PaymentRefund newRefund(PaymentOrder order, long amount, String reason, Instant now) {
        PaymentRefund refund = new PaymentRefund();
        refund.setId(UUID.randomUUID().toString());
        refund.setOrderId(order.getId());
        refund.setRefundNo(nextRefundNo(now));
        refund.setAmountCents(amount);
        refund.setStatus("PROCESSING");
        refund.setReason(reason);
        refund.setCreatedAt(now);
        refund.setUpdatedAt(now);
        refundMapper.insert(refund);
        return refund;
    }

    private static String nextRefundNo(Instant now) {
        String stamp = now.toString().replaceAll("\\D", "").substring(0, 14);
        byte[] bytes = new byte[5];
        RANDOM.nextBytes(bytes);
        return "RF" + stamp + HexFormat.of().formatHex(bytes);
    }

    // ---------- admin refunds ----------

    @Transactional
    public PaymentRefund createRefund(String actorId, String orderId, long amount,
                                      String reason) {
        PaymentOrder order = orderMapper.lockById(orderId);
        if (order == null) {
            throw new ApiException(HttpStatus.NOT_FOUND, "order_not_found", "没有找到这个订单");
        }
        if (!"PAID".equals(order.getStatus()) && !"PARTIALLY_REFUNDED".equals(order.getStatus())) {
            throw new ApiException(HttpStatus.CONFLICT, "order_not_refundable",
                    "只有已支付（部分退款）订单可以发起退款。");
        }
        PaymentProvider provider = provider(order.getChannel());
        if (provider == null) {
            throw new ApiException(HttpStatus.CONFLICT, "channel_unavailable", "支付渠道未配置。");
        }
        if (refundMapper.hasProcessing(orderId)) {
            throw new ApiException(HttpStatus.CONFLICT, "refund_in_progress", "已有处理中的退款单。");
        }
        if (refundMapper.sumActiveRefunded(orderId) + amount > order.getAmountCents()) {
            throw new ApiException(HttpStatus.CONFLICT, "refund_exceeds_order",
                    "累计退款超过订单金额。");
        }
        Instant now = Instant.now();
        VipPlan plan = planMapper.selectById(order.getPlanId());
        PaymentRefund refund = newRefund(order, amount, reason, now);
        order.setStatus("REFUNDING");
        order.setUpdatedAt(now);
        orderMapper.updateById(order);
        try {
            String channelRefundNo = provider.submitRefund(order, refund, plan);
            refund.setChannelRefundNo(channelRefundNo);
            refund.setUpdatedAt(now);
            refundMapper.updateById(refund);
        } catch (Exception ex) {
            refund.setStatus("FAILED");
            refund.setUpdatedAt(now);
            refundMapper.updateById(refund);
            rejudgeOrderAfterRefund(order.getId(), now);
            log.error("Refund submission failed order={}", orderId, ex);
        }
        auditService.record(actorId, "payment.refund_created", "PAYMENT_ORDER", orderId,
                java.util.Map.of("amountCents", amount, "refundNo", refund.getRefundNo()), null);
        return refundMapper.selectById(refund.getId());
    }

    @Transactional
    public String handleRefundCallback(String channel, String body) {
        PaymentProvider provider = provider(channel);
        Instant now = Instant.now();
        if (provider == null) {
            recordCallback(channel, "REFUND", null, body, "FAILED", "channel not configured", now);
            throw new ApiException(HttpStatus.NOT_FOUND, "channel_not_found", "渠道不存在。");
        }
        PaymentProvider.ParsedCallback parsed;
        try {
            parsed = provider.parseRefundCallback(body);
        } catch (Exception ex) {
            recordCallback(channel, "REFUND", null, body, "FAILED", ex.getMessage(), now);
            return acknowledge();
        }
        recordCallback(channel, "REFUND", parsed.channelRefundNo(), body, "HANDLED", null, now);
        if (parsed.channelRefundNo() == null) {
            return acknowledge();
        }
        PaymentRefund refund = refundMapper.findByChannelRefundNo(parsed.channelRefundNo());
        if (refund == null || !"PROCESSING".equals(refund.getStatus())) {
            return acknowledge(); // duplicate or unknown, idempotent
        }
        refund.setStatus(parsed.success() ? "SUCCESS" : "FAILED");
        refund.setUpdatedAt(now);
        refundMapper.updateById(refund);
        rejudgeOrderAfterRefund(refund.getOrderId(), now);
        auditService.record(null, parsed.success() ? "payment.refund_succeeded"
                : "payment.refund_failed", "PAYMENT_ORDER", refund.getOrderId(),
                java.util.Map.of("refundNo", refund.getRefundNo()), null);
        if (parsed.success()) {
            maybeCancelSubscriptionOnFullRefund(refund, now);
        }
        return acknowledge();
    }

    /** Full refund cancels the PAYMENT-source subscription (design 7.3 默认). */
    private void maybeCancelSubscriptionOnFullRefund(PaymentRefund refund, Instant now) {
        PaymentOrder order = orderMapper.selectById(refund.getOrderId());
        if (order == null) {
            return;
        }
        long succeeded = refundMapper.sumSucceededRefunded(order.getId());
        if (succeeded < order.getAmountCents()) {
            return; // partial refunds keep the subscription
        }
        VipSubscription active = subscriptionMapper.lockActiveByUser(order.getUserId());
        if (active != null && "PAYMENT".equals(active.getSource())
                && active.getPlanId().equals(order.getPlanId())) {
            active.setStatus("CANCELLED");
            active.setUpdatedAt(now);
            subscriptionMapper.updateById(active);
            membershipMapper.delete(new QueryWrapper<AppMembership>()
                    .eq("user_id", order.getUserId()).eq("source", "VIP"));
            publishOutbox(order.getUserId(), "vip.changed",
                    java.util.Map.of("userId", order.getUserId(), "status", "CANCELLED",
                            "reason", "full_refund"), now);
        }
    }

    private void rejudgeOrderAfterRefund(String orderId, Instant now) {
        PaymentOrder order = orderMapper.lockById(orderId);
        if (order == null) {
            return;
        }
        if (refundMapper.hasProcessing(orderId)) {
            return; // stay in REFUNDING until the last ticket settles
        }
        long succeeded = refundMapper.sumSucceededRefunded(orderId);
        if (succeeded == 0) {
            order.setStatus("PAID");
        } else if (succeeded >= order.getAmountCents()) {
            order.setStatus("REFUNDED");
        } else {
            order.setStatus("PARTIALLY_REFUNDED");
        }
        order.setUpdatedAt(now);
        orderMapper.updateById(order);
    }

    // ---------- jobs ----------

    @Transactional
    public int closeStaleOrders(Duration window) {
        Instant now = Instant.now();
        List<PaymentOrder> stale = orderMapper.findStaleCreated(now.minus(window));
        for (PaymentOrder order : stale) {
            PaymentOrder locked = orderMapper.lockById(order.getId());
            if (!"CREATED".equals(locked.getStatus())) {
                continue;
            }
            locked.setStatus("CLOSED");
            locked.setUpdatedAt(now);
            orderMapper.updateById(locked);
            auditService.record(null, "payment.order_closed", "PAYMENT_ORDER", locked.getId(),
                    null, null);
        }
        return stale.size();
    }

    @Transactional
    public int reconcileRefunds() {
        int checked = 0;
        for (PaymentRefund refund : refundMapper.findProcessing()) {
            PaymentOrder order = orderMapper.selectById(refund.getOrderId());
            if (order == null) {
                continue;
            }
            PaymentProvider provider = provider(order.getChannel());
            if (provider == null) {
                continue;
            }
            checked++;
            try {
                String raw = provider.queryRefund(refund);
                PaymentProvider.ParsedCallback parsed = provider.parseRefundCallback(raw);
                if (parsed == null || parsed.channelRefundNo() == null) {
                    continue;
                }
                refund.setStatus(parsed.success() ? "SUCCESS" : "FAILED");
                refund.setUpdatedAt(Instant.now());
                refundMapper.updateById(refund);
                rejudgeOrderAfterRefund(order.getId(), Instant.now());
            } catch (Exception ex) {
                log.warn("Refund reconcile query failed refundNo={}", refund.getRefundNo(), ex);
            }
        }
        return checked;
    }

    // ---------- helpers ----------

    private void recordCallback(String channel, String type, String tradeNo, String payload,
                                String status, String error, Instant now) {
        PaymentCallback callback = new PaymentCallback();
        callback.setChannel(channel);
        callback.setType(type);
        callback.setChannelTradeNo(tradeNo);
        callback.setPayload(payload);
        callback.setProcessStatus(status);
        callback.setError(error);
        callback.setCreatedAt(now);
        callbackMapper.insert(callback);
    }

    private void publishOutbox(String userId, String eventType, java.util.Map<String, Object> data,
                               Instant now) {
        outboxMapper.insert(OutboxEvent.pending("USER", userId, eventType,
                jsonMapper.valueToTree(data).toString(), now));
    }

    private static String acknowledge() {
        return "{\"code\":\"SUCCESS\"}";
    }
}
