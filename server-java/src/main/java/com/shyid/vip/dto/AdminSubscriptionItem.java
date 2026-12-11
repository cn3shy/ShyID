package com.shyid.vip.dto;

import java.time.Instant;

public record AdminSubscriptionItem(
        Long id,
        String userId,
        String planId,
        String planName,
        String status,
        String source,
        Instant startedAt,
        Instant expiresAt,
        Instant createdAt
) {
}
