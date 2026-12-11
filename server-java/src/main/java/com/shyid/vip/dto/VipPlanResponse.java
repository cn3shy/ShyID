package com.shyid.vip.dto;

import java.time.Instant;

public record VipPlanResponse(
        String id,
        String name,
        int level,
        String description,
        int durationDays,
        long priceCents,
        String currency,
        String benefits,
        String appEntitlements,
        boolean active,
        int sort,
        Instant createdAt
) {
}
