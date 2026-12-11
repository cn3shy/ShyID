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
 * GitHub OAuth2 inbound login. Identity comes from /user (numeric id); email
 * is never used for account matching (design 4.5 anti-merge rule).
 */
@Component
public class GitHubProvider implements InboundAuthProvider {

    private static final String AUTHORIZE = "https://github.com/login/oauth/authorize";
    private static final String TOKEN = "https://github.com/login/oauth/access_token";
    private static final String USER = "https://api.github.com/user";

    private final ShyIdProperties properties;
    private final RestClient restClient = RestClient.create();

    public GitHubProvider(ShyIdProperties properties) {
        this.properties = properties;
    }

    @Override
    public String id() {
        return "github";
    }

    @Override
    public String displayName() {
        return "GitHub";
    }

    @Override
    public boolean isConfigured() {
        return properties.githubClientId() != null && !properties.githubClientId().isBlank()
                && properties.githubClientSecret() != null && !properties.githubClientSecret().isBlank();
    }

    @Override
    public String authorizationUrl(String state, String redirectUri) {
        return AUTHORIZE
                + "?client_id=" + properties.githubClientId()
                + "&redirect_uri=" + URLEncoder.encode(redirectUri, StandardCharsets.UTF_8)
                + "&state=" + URLEncoder.encode(state, StandardCharsets.UTF_8)
                + "&scope=read:user";
    }

    @Override
    public ExternalIdentity exchange(String code, String redirectUri) {
        JsonNode token = restClient.post()
                .uri(TOKEN)
                .header(HttpHeaders.ACCEPT, MediaType.APPLICATION_JSON_VALUE)
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body("client_id=" + properties.githubClientId()
                        + "&client_secret=" + properties.githubClientSecret()
                        + "&code=" + URLEncoder.encode(code, StandardCharsets.UTF_8)
                        + "&redirect_uri=" + URLEncoder.encode(redirectUri, StandardCharsets.UTF_8))
                .retrieve()
                .body(JsonNode.class);
        if (token == null || !token.hasNonNull("access_token")) {
            throw new IllegalStateException("GitHub token exchange failed");
        }
        JsonNode user = restClient.get()
                .uri(USER)
                .header(HttpHeaders.AUTHORIZATION,
                        "Bearer " + token.get("access_token").asText())
                .header(HttpHeaders.ACCEPT, MediaType.APPLICATION_JSON_VALUE)
                .retrieve()
                .body(JsonNode.class);
        if (user == null || !user.hasNonNull("id")) {
            throw new IllegalStateException("GitHub user fetch failed");
        }
        return new ExternalIdentity(
                String.valueOf(user.get("id").asLong()),
                null,
                user.path("name").asText(user.path("login").asText("GitHub 用户")),
                user.path("avatar_url").asText(null));
    }
}
