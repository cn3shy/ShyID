package com.shyid.app.dto;

import java.time.Instant;

public record AppResponse(
        String id,
        String name,
        String description,
        String logoUrl,
        String homepageUrl,
        String ownerUserId,
        String ownerUsername,
        String ownerDisplayName,
        String identityScopeAppId,
        String identityScopeMode,
        String status,
        Instant createdAt
) {
}
