package com.shyid.auth.passkey.dto;

import java.time.Instant;
import java.util.List;

public record PasskeyResponse(
        String credentialId,
        String label,
        List<String> transports,
        Instant createdAt,
        Instant lastUsedAt,
        boolean backupEligible,
        boolean backupState
) {
}
