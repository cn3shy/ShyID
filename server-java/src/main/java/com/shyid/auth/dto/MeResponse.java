package com.shyid.auth.dto;

public record MeResponse(
        String id,
        String username,
        String displayName,
        String role,
        boolean mustChangePassword
) {
}
