package com.shyid.auth.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * username/password are always required; the SPA resubmits them together with
 * {@code mfaTicket} + {@code totp} on the second step of an MFA login.
 */
public record LoginRequest(
        @NotBlank @Size(max = 64) String username,
        @NotBlank @Size(max = 128) String password,
        @Size(max = 64) String mfaTicket,
        @Size(max = 32) String totp
) {
}
