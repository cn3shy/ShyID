package com.shyid.integration.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.Map;

/** One aggregated usage event reported by an app server. */
public record InternalUsageEventRequest(
        @NotBlank @Size(max = 36) String userId,
        @NotBlank @Size(max = 64) String eventType,
        Long quantity,
        @Size(max = 16) String unit,
        Map<String, Object> metadata,
        @NotBlank @Size(max = 128) String idempotencyKey,
        Instant occurredAt
) {
}
