package com.shyid.user.dto;

import java.time.Instant;

public record CreatedInvite(String code, String codeHash, int maxUses, Instant expiresAt) {
}
