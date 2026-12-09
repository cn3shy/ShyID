package com.shyid.admin.dto;

import java.time.Instant;

public record UserSummary(
        String id,
        String username,
        String displayName,
        String role,
        String status,
        Instant lastLoginAt,
        Instant createdAt
) {
}
