package com.shyid.auth.oidc;

import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.ClientAuthenticationMethod;
import org.springframework.security.oauth2.core.OAuth2RefreshToken;
import org.springframework.security.oauth2.server.authorization.OAuth2TokenType;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClient;
import org.springframework.security.oauth2.server.authorization.settings.TokenSettings;
import org.springframework.security.oauth2.server.authorization.token.DefaultOAuth2TokenContext;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;

class PublicClientRefreshTokenGeneratorTest {

    private static final Instant NOW = Instant.parse("2026-12-16T00:00:00Z");

    @Test
    void generatesRefreshTokenForPublicClient() {
        PublicClientRefreshTokenGenerator generator =
                new PublicClientRefreshTokenGenerator(Clock.fixed(NOW, ZoneOffset.UTC));

        OAuth2RefreshToken token = generator.generate(context(OAuth2TokenType.REFRESH_TOKEN));

        assertThat(token).isNotNull();
        assertThat(token.getTokenValue()).hasSizeGreaterThanOrEqualTo(128);
        assertThat(token.getIssuedAt()).isEqualTo(NOW);
        assertThat(token.getExpiresAt()).isEqualTo(NOW.plus(Duration.ofDays(30)));
    }

    @Test
    void returnsNullForNonRefreshToken() {
        PublicClientRefreshTokenGenerator generator =
                new PublicClientRefreshTokenGenerator(Clock.fixed(NOW, ZoneOffset.UTC));

        assertThat(generator.generate(context(OAuth2TokenType.ACCESS_TOKEN))).isNull();
    }

    @Test
    void generatesUniqueTokenValues() {
        PublicClientRefreshTokenGenerator generator =
                new PublicClientRefreshTokenGenerator(Clock.fixed(NOW, ZoneOffset.UTC));

        OAuth2RefreshToken first = generator.generate(context(OAuth2TokenType.REFRESH_TOKEN));
        OAuth2RefreshToken second = generator.generate(context(OAuth2TokenType.REFRESH_TOKEN));

        assertThat(first).isNotNull();
        assertThat(second).isNotNull();
        assertThat(first.getTokenValue()).isNotEqualTo(second.getTokenValue());
    }

    private DefaultOAuth2TokenContext context(OAuth2TokenType tokenType) {
        RegisteredClient client = RegisteredClient.withId("registered-id")
                .clientId("public-client")
                .clientName("Desktop client")
                .clientAuthenticationMethod(ClientAuthenticationMethod.NONE)
                .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
                .authorizationGrantType(AuthorizationGrantType.REFRESH_TOKEN)
                .redirectUri("http://127.0.0.1/callback")
                .scope("openid")
                .tokenSettings(TokenSettings.builder()
                        .reuseRefreshTokens(false)
                        .refreshTokenTimeToLive(Duration.ofDays(30))
                        .build())
                .build();
        return DefaultOAuth2TokenContext.builder()
                .registeredClient(client)
                .tokenType(tokenType)
                .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
                .build();
    }
}
