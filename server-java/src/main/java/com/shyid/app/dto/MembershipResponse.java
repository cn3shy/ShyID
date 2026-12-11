package com.shyid.app.dto;

import java.time.Instant;

public record MembershipResponse(
        Long id,
        String appId,
        String userId,
        String username,
        String displayName,
        String avatarUrl,
        String role,
        String status,
        String source,
        Instant expiresAt,
        Instant createdAt
) {
}
