package com.shyid.app.dto;

import jakarta.validation.constraints.Size;

import java.util.List;

public record UpdateClientRequest(
        Boolean enabled,
        List<@Size(max = 100) String> scopes,
        @Size(max = 200) String clientName,
        List<@Size(max = 512) String> redirectUris,
        List<@Size(max = 512) String> postLogoutRedirectUris,
        @Size(max = 512) String backchannelLogoutUri,
        Boolean deviceFlowEnabled,
        Boolean requireMfa,
        @Size(max = 255) String audience,
        Long accessTokenTtlSeconds,
        Long refreshTokenTtlSeconds,
        Long deviceCodeTtlSeconds
) {
}
