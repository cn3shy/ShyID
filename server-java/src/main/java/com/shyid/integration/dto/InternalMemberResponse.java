package com.shyid.integration.dto;

import java.time.Instant;

public record InternalMemberResponse(
        String appId,
        String userId,
        String username,
        String displayName,
        String role,
        String status,
        String source,
        Instant expiresAt
) {
}
