package com.shyid.webhook.job;

import com.shyid.webhook.service.WebhookService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Webhook deliverer (design 5.5): due PENDING deliveries are POSTed with
 * HMAC signatures; failures back off and dead-letter after 5 attempts.
 */
@Component
public class WebhookDeliveryJob {

    private static final Logger log = LoggerFactory.getLogger(WebhookDeliveryJob.class);

    private final WebhookService webhookService;

    public WebhookDeliveryJob(WebhookService webhookService) {
        this.webhookService = webhookService;
    }

    @Scheduled(initialDelay = 45_000, fixedDelay = 15_000)
    public void deliver() {
        int attempted = webhookService.deliverDue();
        if (attempted > 0) {
            log.debug("Webhook deliverer attempted {} deliveries", attempted);
        }
    }
}
