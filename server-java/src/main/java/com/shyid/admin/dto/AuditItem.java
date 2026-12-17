package com.shyid.admin.dto;

import java.time.Instant;

public record AuditItem(
        Long id,
        String actorUserId,
        String actorUsername,
        String actorDisplayName,
        String action,
        String targetType,
        String targetId,
        String detail,
        String ipHash,
        Instant createdAt
) {
}
