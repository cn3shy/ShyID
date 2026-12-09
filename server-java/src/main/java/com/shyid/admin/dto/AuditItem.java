package com.shyid.admin.dto;

import java.time.Instant;

public record AuditItem(
        Long id,
        String actorUserId,
        String action,
        String targetType,
        String targetId,
        String ipHash,
        Instant createdAt
) {
}
