package com.shyid.points.dto;

import java.time.Instant;

public record PointTransactionItem(
        Long id,
        String appId,
        long delta,
        String type,
        String source,
        String refType,
        String refId,
        String note,
        long balanceAfter,
        Instant createdAt
) {
}
