package com.shyid.app.dto;

import java.time.Instant;
import java.util.List;

public record MembershipResponse(
        Long id,
        String appId,
        String userId,
        String username,
        List<String> roles,
        String status,
        Instant createdAt
) {
}
