package com.shyid.identity.provider;

import com.shyid.common.config.ShyIdProperties;
import tools.jackson.databind.JsonNode;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

/**
 * Generic OIDC inbound login driven by discovery (design 4.5). sub is the
 * only stable identifier; email is ignored for matching.
 */
@Component
public class GenericOidcProvider implements InboundAuthProvider {

    private final ShyIdProperties properties;
    private final RestClient restClient = RestClient.create();

    public GenericOidcProvider(ShyIdProperties properties) {
        this.properties = properties;
    }

    @Override
    public String id() {
        return "oidc";
    }

    @Override
    public String displayName() {
        String issuer = properties.oidcIssuer();
        return issuer == null || issuer.isBlank() ? "OIDC" : issuer.replaceFirst("^https?://", "");
    }

    @Override
    public boolean isConfigured() {
        return notBlank(properties.oidcIssuer()) && notBlank(properties.oidcClientId())
                && notBlank(properties.oidcClientSecret());
    }

    @Override
    public String authorizationUrl(String state, String redirectUri) {
        JsonNode discovery = discovery();
        return discovery.path("authorization_endpoint").asText()
                + "?client_id=" + properties.oidcClientId()
                + "&redirect_uri=" + URLEncoder.encode(redirectUri, StandardCharsets.UTF_8)
                + "&response_type=code"
                + "&scope=" + URLEncoder.encode("openid profile", StandardCharsets.UTF_8)
                + "&state=" + URLEncoder.encode(state, StandardCharsets.UTF_8);
    }

    @Override
    public ExternalIdentity exchange(String code, String redirectUri) {
        JsonNode discovery = discovery();
        JsonNode token = restClient.post()
                .uri(discovery.path("token_endpoint").asText())
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body("grant_type=authorization_code"
                        + "&code=" + URLEncoder.encode(code, StandardCharsets.UTF_8)
                        + "&redirect_uri=" + URLEncoder.encode(redirectUri, StandardCharsets.UTF_8)
                        + "&client_id=" + properties.oidcClientId()
                        + "&client_secret=" + properties.oidcClientSecret())
                .retrieve()
                .body(JsonNode.class);
        if (token == null || !token.hasNonNull("access_token")) {
            throw new IllegalStateException("OIDC token exchange failed");
        }
        JsonNode userinfo = restClient.get()
                .uri(discovery.path("userinfo_endpoint").asText())
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token.get("access_token").asText())
                .header(HttpHeaders.ACCEPT, MediaType.APPLICATION_JSON_VALUE)
                .retrieve()
                .body(JsonNode.class);
        if (userinfo == null || !userinfo.hasNonNull("sub")) {
            throw new IllegalStateException("OIDC userinfo fetch failed");
        }
        return new ExternalIdentity(
                userinfo.get("sub").asText(),
                null,
                userinfo.path("preferred_username").asText(userinfo.path("name").asText("OIDC 用户")),
                userinfo.path("picture").asText(null));
    }

    private JsonNode discovery() {
        String issuer = properties.oidcIssuer();
        JsonNode node = restClient.get()
                .uri(issuer.endsWith("/") ? issuer + ".well-known/openid-configuration"
                        : issuer + "/.well-known/openid-configuration")
                .retrieve()
                .body(JsonNode.class);
        if (node == null || node.path("authorization_endpoint").isMissingNode()) {
            throw new IllegalStateException("OIDC discovery failed");
        }
        return node;
    }

    private static boolean notBlank(String value) {
        return value != null && !value.isBlank();
    }
}
