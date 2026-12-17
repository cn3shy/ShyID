package com.shyid.app.dto;

import java.time.Instant;

public record AppJoinRequestResponse(
        Long id,
        String appId,
        String userId,
        String username,
        String displayName,
        String avatarUrl,
        String note,
        String status,
        Instant createdAt,
        Instant reviewedAt
) {
}
