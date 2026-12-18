package com.shyid.app.dto;

import java.time.Instant;

public record ClientSecretResponse(
        String clientId,
        String clientSecret,
        Instant previousSecretExpiresAt
) {
}
