package com.shyid.account.dto;

public record EmailVerificationResponse(
        String email,
        boolean emailVerified
) {
}
