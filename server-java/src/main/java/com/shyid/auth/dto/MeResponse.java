package com.shyid.auth.dto;

public record MeResponse(
        String id,
        String username,
        String displayName,
        String avatarUrl,
        String bio,
        String email,
        boolean emailVerified,
        boolean passwordSet,
        String role,
        boolean mustChangePassword
) {
}
