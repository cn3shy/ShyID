package com.shyid.payment.job;

import com.shyid.payment.service.PaymentService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * Closes stale CREATED orders (design 7.3). The close window must stay below
 * the channel prepay validity (WeChat scan/JSAPI ≈ 2 hours).
 */
@Component
public class PaymentCloseJob {

    private static final Logger log = LoggerFactory.getLogger(PaymentCloseJob.class);
    private static final Duration CLOSE_WINDOW = Duration.ofHours(2);

    private final PaymentService paymentService;

    public PaymentCloseJob(PaymentService paymentService) {
        this.paymentService = paymentService;
    }

    @Scheduled(initialDelay = 120_000, fixedDelay = 300_000)
    public void closeStale() {
        int closed = paymentService.closeStaleOrders(CLOSE_WINDOW);
        if (closed > 0) {
            log.info("Payment close job closed {} stale CREATED orders", closed);
        }
    }
}
