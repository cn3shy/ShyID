package com.shyid.auth.dto;

import jakarta.validation.constraints.Size;

public record UpdateProfileRequest(
        @Size(min = 1, max = 32) String displayName,
        @Size(max = 512) String avatarUrl,
        @Size(max = 280) String bio
) {
}
