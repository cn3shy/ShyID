package com.shyid.vip.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Admin grant / extend (design 7.2). days overrides the plan duration. */
public record AdminGrantRequest(
        @NotBlank @Size(max = 36) String userId,
        @NotBlank @Size(max = 32) String planId,
        @Min(1) @Max(3650) Integer days
) {
}
