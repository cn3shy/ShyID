package com.shyid.common.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * ShyID runtime configuration. Values come from environment variables and
 * application-*.yml; secrets must never be committed.
 */
@ConfigurationProperties(prefix = "shyid")
public record ShyIdProperties(
        String baseUrl,
        String issuer,
        String cookieName,
        boolean cookieSecure,
        Owner owner,
        String encryptionKey
) {

    public ShyIdProperties {
        if (baseUrl == null || baseUrl.isBlank()) {
            baseUrl = "http://localhost:8088";
        }
        if (issuer == null || issuer.isBlank()) {
            issuer = baseUrl;
        }
        if (cookieName == null || cookieName.isBlank()) {
            cookieName = "SHYID_SESSION";
        }
    }

    public record Owner(String username, String password) {
        public Owner {
            if (username == null || username.isBlank()) {
                username = "owner";
            }
        }
    }
}
