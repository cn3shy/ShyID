package com.shyid.app.dto;

import java.time.Instant;

public record MembershipResponse(
        Long id,
        String appId,
        String userId,
        String username,
        String status,
        Instant createdAt
) {
}
