package com.shyid.auth.mfa.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Disabling TOTP requires the password and a current code (TOTP or recovery). */
public record MfaDisableRequest(
        @NotBlank @Size(max = 128) String password,
        @NotBlank @Size(max = 32) String code
) {
}
