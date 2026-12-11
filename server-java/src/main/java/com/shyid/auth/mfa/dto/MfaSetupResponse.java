package com.shyid.auth.mfa.dto;

/**
 * A pending TOTP secret. Shown once; only the AES-GCM cipher is stored, and the
 * enrollment becomes active after {@code POST /me/mfa/enable} confirms a code.
 */
public record MfaSetupResponse(String secret, String otpauthUri) {
}
