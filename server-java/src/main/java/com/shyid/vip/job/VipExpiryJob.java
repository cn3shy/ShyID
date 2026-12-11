package com.shyid.vip.job;

import com.shyid.vip.service.VipService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Instant;

/**
 * VIP expiry sweep (design 7.2): ACTIVE subscriptions past expires_at are
 * marked EXPIRED and their source=VIP app memberships revoked.
 */
@Component
public class VipExpiryJob {

    private static final Logger log = LoggerFactory.getLogger(VipExpiryJob.class);

    private final VipService vipService;

    public VipExpiryJob(VipService vipService) {
        this.vipService = vipService;
    }

    @Scheduled(initialDelay = 60_000, fixedDelay = 300_000)
    public void expireDueSubscriptions() {
        int expired = vipService.expireDue(Instant.now());
        if (expired > 0) {
            log.info("VIP expiry sweep marked {} subscriptions EXPIRED", expired);
        }
    }
}
