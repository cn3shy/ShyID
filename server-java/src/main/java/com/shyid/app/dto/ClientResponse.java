package com.shyid.app.dto;

import java.util.List;

public record ClientResponse(
        String clientId,
        String clientName,
        String kind,
        boolean enabled,
        List<String> scopes,
        List<String> redirectUris,
        String clientSecret
) {
}
