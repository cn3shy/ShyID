package com.shyid.payment.job;

import com.shyid.payment.service.PaymentService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Refund reconciliation backstop (design 7.3): asks the channel for the
 * state of stuck PROCESSING refund tickets when callbacks go missing.
 */
@Component
public class PaymentReconcileJob {

    private static final Logger log = LoggerFactory.getLogger(PaymentReconcileJob.class);

    private final PaymentService paymentService;

    public PaymentReconcileJob(PaymentService paymentService) {
        this.paymentService = paymentService;
    }

    @Scheduled(initialDelay = 180_000, fixedDelay = 900_000)
    public void reconcile() {
        int checked = paymentService.reconcileRefunds();
        if (checked > 0) {
            log.info("Payment reconcile queried {} in-flight refunds", checked);
        }
    }
}
