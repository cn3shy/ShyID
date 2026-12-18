package com.shyid.app.dto;

public record MyAppResponse(
        String appId,
        String name,
        String logoUrl,
        String homepageUrl,
        java.util.List<String> scopes,
        java.time.Instant authorizedAt,
        java.time.Instant lastUsedAt
) {
}
