package com.shyid.auth.mfa.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record MfaEnableRequest(
        @NotBlank @Size(max = 32) String code
) {
}
