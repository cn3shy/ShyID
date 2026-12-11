package com.shyid.points.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Admin manual adjustment; requires Idempotency-Key header (design 6.4). */
public record AdminAdjustRequest(
        @NotNull @Max(1_000_000) Long amount,
        @NotBlank @Size(min = 1, max = 255) String reason
) {
}
