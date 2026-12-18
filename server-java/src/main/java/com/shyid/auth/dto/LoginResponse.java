package com.shyid.auth.dto;

/**
 * Full login returns {@code user} (+ optional {@code returnTo}). When the
 * account has TOTP enabled, the first login response instead carries
 * {@code mfaRequired=true} and a one-time {@code mfaTicket}; no session is
 * created until the ticket is redeemed with a valid code.
 */
public record LoginResponse(MeResponse user, String returnTo,
                            boolean mfaRequired, String mfaTicket,
                            boolean mfaEnrollmentRequired) {

    public static LoginResponse complete(MeResponse user, String returnTo) {
        return new LoginResponse(user, returnTo, false, null, false);
    }

    public static LoginResponse challenge(String ticket) {
        return new LoginResponse(null, null, true, ticket, false);
    }

    public static LoginResponse enrollmentRequired(String ticket, String returnTo) {
        return new LoginResponse(null, returnTo, false, ticket, true);
    }
}
