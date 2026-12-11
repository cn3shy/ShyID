package com.shyid.points.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Internal award/spend request (design 6.3). idempotencyKey is app-scoped. */
public record InternalPointsChangeRequest(
        @NotBlank @Size(max = 36) String userId,
        @Min(1) @Max(1_000_000) long amount,
        @NotBlank @Size(max = 128) String idempotencyKey,
        @Size(max = 255) String note,
        @Size(max = 128) String refId
) {
}
