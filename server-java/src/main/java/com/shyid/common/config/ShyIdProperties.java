package com.shyid.common.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;

/**
 * ShyID runtime configuration. Values come from environment variables and
 * application-*.yml; secrets must never be committed.
 */
@ConfigurationProperties(prefix = "shyid")
public record ShyIdProperties(
        String baseUrl,
        String issuer,
        String webBaseUrl,
        List<String> corsAllowedOrigins,
        String cookieName,
        boolean cookieSecure,
        Owner owner,
        String encryptionKey,
        String jwtPrivateKey,
        String jwtPrivateKeyPath,
        String jwtKeyDirectory,
        String jwtKeyId,
        String githubClientId,
        String githubClientSecret,
        String oidcIssuer,
        String oidcClientId,
        String oidcClientSecret,
        long userIdleTimeoutSeconds,
        long userAbsoluteTimeoutSeconds,
        long adminIdleTimeoutSeconds,
        long adminAbsoluteTimeoutSeconds,
        int clientSecretGraceHours,
        Email email,
        WebAuthn webAuthn
) {

    public ShyIdProperties {
        if (baseUrl == null || baseUrl.isBlank()) {
            baseUrl = "http://localhost:8088";
        }
        if (issuer == null || issuer.isBlank()) {
            issuer = baseUrl;
        }
        if (webBaseUrl == null || webBaseUrl.isBlank()) {
            // The SPA is deployed independently; OIDC browser redirects land here.
            webBaseUrl = "http://localhost:5173";
        }
        webBaseUrl = webBaseUrl.replaceAll("/+$", "");
        if (corsAllowedOrigins == null) {
            corsAllowedOrigins = new ArrayList<>();
        }
        corsAllowedOrigins = corsAllowedOrigins.stream()
                .filter(value -> value != null && !value.isBlank())
                .map(value -> value.replaceAll("/+$", ""))
                .toList();
        if (cookieName == null || cookieName.isBlank()) {
            cookieName = "SHYID_SESSION";
        }
        if (userIdleTimeoutSeconds <= 0) {
            userIdleTimeoutSeconds = 7L * 24 * 60 * 60;
        }
        if (userAbsoluteTimeoutSeconds <= 0) {
            userAbsoluteTimeoutSeconds = 30L * 24 * 60 * 60;
        }
        if (adminIdleTimeoutSeconds <= 0) {
            adminIdleTimeoutSeconds = 30L * 60;
        }
        if (adminAbsoluteTimeoutSeconds <= 0) {
            adminAbsoluteTimeoutSeconds = 12L * 60 * 60;
        }
        if (clientSecretGraceHours <= 0) {
            clientSecretGraceHours = 24;
        }
        if (email == null) {
            email = new Email(false, "no-reply@shyid.local", "ShyID", false);
        }
        String defaultHost = hostOf(webBaseUrl);
        if (webAuthn == null) {
            webAuthn = new WebAuthn(defaultHost, "ShyID", List.of(webBaseUrl));
        } else {
            if (webAuthn.rpId() == null || webAuthn.rpId().isBlank()) {
                webAuthn = new WebAuthn(defaultHost, webAuthn.rpName(),
                        webAuthn.allowedOrigins());
            }
            if (webAuthn.rpName() == null || webAuthn.rpName().isBlank()) {
                webAuthn = new WebAuthn(webAuthn.rpId(), "ShyID",
                        webAuthn.allowedOrigins());
            }
            if (webAuthn.allowedOrigins() == null || webAuthn.allowedOrigins().isEmpty()) {
                webAuthn = new WebAuthn(webAuthn.rpId(), webAuthn.rpName(),
                        List.of(webBaseUrl));
            }
        }
    }

    private static String hostOf(String url) {
        try {
            String host = URI.create(url).getHost();
            return host == null || host.isBlank() ? "localhost" : host;
        } catch (IllegalArgumentException exception) {
            return "localhost";
        }
    }

    public record Owner(String username, String password) {
        public Owner {
            if (username == null || username.isBlank()) {
                username = "owner";
            }
        }
    }

    public record Email(boolean enabled, String from, String fromName,
                        boolean devLogEnabled) {
        public Email {
            if (from == null || from.isBlank()) {
                from = "no-reply@shyid.local";
            }
            from = from.trim();
            if (fromName == null || fromName.isBlank()) {
                fromName = "ShyID";
            }
            fromName = fromName.trim();
        }
    }

    public record WebAuthn(String rpId, String rpName, List<String> allowedOrigins) {
    }
}
