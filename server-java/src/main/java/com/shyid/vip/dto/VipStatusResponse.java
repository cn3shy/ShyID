package com.shyid.vip.dto;

import java.time.Instant;

public record VipStatusResponse(
        String userId,
        boolean active,
        String planId,
        String planName,
        int level,
        Instant startedAt,
        Instant expiresAt,
        String benefits
) {
}
