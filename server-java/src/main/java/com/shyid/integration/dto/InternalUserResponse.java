package com.shyid.integration.dto;

import java.time.Instant;

/** Minimal user payload for internal consumers. Never includes email fields. */
public record InternalUserResponse(
        String id,
        String username,
        String displayName,
        String avatarUrl,
        Instant createdAt
) {
}
