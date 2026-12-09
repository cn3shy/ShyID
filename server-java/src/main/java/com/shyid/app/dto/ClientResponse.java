package com.shyid.app.dto;

public record ClientResponse(
        String clientId,
        String clientName,
        String kind,
        boolean enabled,
        String clientSecret
) {
}
