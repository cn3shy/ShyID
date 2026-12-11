package com.shyid.vip.dto;

import java.time.Instant;

/** Internal VIP lookup (design 9.5): consent-gated, minimal fields. */
public record InternalVipResponse(
        String userId,
        boolean active,
        String planId,
        String planName,
        int level,
        Instant expiresAt,
        String benefits,
        String appEntitlements
) {
}
