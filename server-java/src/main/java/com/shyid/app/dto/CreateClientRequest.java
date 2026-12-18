package com.shyid.app.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.List;

public record CreateClientRequest(
        @NotBlank @Size(max = 200) String clientName,
        @Pattern(regexp = "WEB|PUBLIC", message = "客户端类型不正确") String kind,
        List<@Size(max = 512) String> redirectUris,
        List<@Size(max = 100) String> scopes,
        Boolean deviceFlowEnabled,
        Boolean requireMfa,
        List<@Size(max = 512) String> postLogoutRedirectUris,
        @Size(max = 512) String backchannelLogoutUri,
        @Size(max = 255) String audience,
        Long accessTokenTtlSeconds,
        Long refreshTokenTtlSeconds,
        Long deviceCodeTtlSeconds
) {
    public CreateClientRequest(String clientName, String kind, List<String> redirectUris,
                               List<String> scopes) {
        this(clientName, kind, redirectUris, scopes, false, false, List.of(),
                null, null, null, null, null);
    }
}
