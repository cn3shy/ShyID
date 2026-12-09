package com.shyid.admin.dto;

import java.time.Instant;

public record InviteResponse(
        String codeHash,
        int maxUses,
        int usedCount,
        Instant expiresAt,
        boolean disabled,
        Instant createdAt
) {
}
