package com.shyid.app.dto;

import java.util.List;

public record ClientResponse(
        String clientId,
        String clientName,
        String kind,
        boolean enabled,
        List<String> scopes,
        List<String> redirectUris,
        String clientSecret,
        boolean deviceFlowEnabled,
        boolean requireMfa,
        List<String> postLogoutRedirectUris,
        String backchannelLogoutUri,
        String audience,
        long accessTokenTtlSeconds,
        long refreshTokenTtlSeconds,
        long deviceCodeTtlSeconds,
        boolean archived,
        boolean secretRotationPending,
        java.time.Instant secretGraceExpiresAt
) {
}
