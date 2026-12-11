package com.shyid.auth.mfa.dto;

/** Status of the current user's TOTP enrollment. */
public record MfaStatusResponse(boolean enabled) {
}
