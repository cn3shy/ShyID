package com.shyid.auth.dto;

import java.time.Instant;
import java.util.List;

public record SessionResponse(
        String id,
        Instant createdAt,
        Instant lastAccessedAt,
        String userAgent,
        String ipHash,
        List<String> methods,
        String acr,
        Instant expiresAt,
        boolean current
) {
}
