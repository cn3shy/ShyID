package com.shyid.vip.job;

import com.shyid.vip.service.VipService;
import com.shyid.webhook.service.WebhookService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Outbox relay (design 8.8): locks PENDING rows with SKIP LOCKED, fans them
 * out to webhooks (S6), and marks them PUBLISHED. Core login / points / VIP
 * flows never depend on this job.
 */
@Component
public class OutboxRelayJob {

    private static final Logger log = LoggerFactory.getLogger(OutboxRelayJob.class);

    private final VipService vipService;
    private final WebhookService webhookService;

    public OutboxRelayJob(VipService vipService, WebhookService webhookService) {
        this.vipService = vipService;
        this.webhookService = webhookService;
    }

    @Scheduled(initialDelay = 30_000, fixedDelay = 30_000)
    public void relay() {
        int published = vipService.relayOutbox(webhookService);
        if (published > 0) {
            log.debug("Outbox relay published {} events", published);
        }
    }
}
