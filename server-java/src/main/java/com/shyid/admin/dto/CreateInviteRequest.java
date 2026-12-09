package com.shyid.admin.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

import java.time.Instant;

public record CreateInviteRequest(
        @Min(1) @Max(1000) Integer maxUses,
        Instant expiresAt
) {
}
