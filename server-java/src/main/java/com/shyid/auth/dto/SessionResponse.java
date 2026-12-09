package com.shyid.auth.dto;

import java.time.Instant;

public record SessionResponse(
        String id,
        Instant createdAt,
        Instant lastAccessedAt,
        String userAgent,
        boolean current
) {
}
