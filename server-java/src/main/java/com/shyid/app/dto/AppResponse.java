package com.shyid.app.dto;

import java.time.Instant;

public record AppResponse(
        String id,
        String dockNo,
        String name,
        String description,
        String logoUrl,
        String homepageUrl,
        String type,
        String status,
        Instant createdAt
) {
}
