package com.shyid.auth.oidc;

import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.ClientAuthenticationMethod;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2ErrorCodes;
import org.springframework.security.oauth2.server.authorization.authentication.OAuth2ClientAuthenticationToken;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClient;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClientRepository;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class PublicClientRefreshAuthenticationProviderTest {

    private final RegisteredClientRepository registeredClientRepository =
            mock(RegisteredClientRepository.class);
    private final PublicClientRefreshAuthenticationProvider provider =
            new PublicClientRefreshAuthenticationProvider(registeredClientRepository);

    @Test
    void authenticatesPublicRefreshRequest() {
        RegisteredClient client = publicClient();
        when(registeredClientRepository.findByClientId("public-client")).thenReturn(client);
        OAuth2ClientAuthenticationToken request = clientAuthentication(Map.of(
                "grant_type", "refresh_token",
                "refresh_token", "rt-1"));

        Authentication authentication = provider.authenticate(request);

        assertThat(authentication).isInstanceOfSatisfying(OAuth2ClientAuthenticationToken.class, result -> {
            assertThat(result.isAuthenticated()).isTrue();
            assertThat(result.getClientAuthenticationMethod())
                    .isEqualTo(ClientAuthenticationMethod.NONE);
            assertThat(result.getRegisteredClient()).isEqualTo(client);
        });
    }

    @Test
    void authenticatesPublicRevocationRequest() {
        RegisteredClient client = publicClient();
        when(registeredClientRepository.findByClientId("public-client")).thenReturn(client);
        OAuth2ClientAuthenticationToken request = clientAuthentication(Map.of(
                "token", "rt-1",
                "token_type_hint", "refresh_token"));

        Authentication authentication = provider.authenticate(request);

        assertThat(authentication).isInstanceOfSatisfying(OAuth2ClientAuthenticationToken.class, result -> {
            assertThat(result.isAuthenticated()).isTrue();
            assertThat(result.getRegisteredClient()).isEqualTo(client);
        });
    }

    @Test
    void leavesPkceAuthorizationCodeToDefaultProvider() {
        OAuth2ClientAuthenticationToken request = clientAuthentication(Map.of(
                "grant_type", "authorization_code",
                "code", "code-1",
                "code_verifier", "verifier-1"));

        assertThat(provider.authenticate(request)).isNull();
    }

    @Test
    void rejectsUnknownClient() {
        when(registeredClientRepository.findByClientId("public-client")).thenReturn(null);
        OAuth2ClientAuthenticationToken request = clientAuthentication(Map.of(
                "grant_type", "refresh_token",
                "refresh_token", "rt-1"));

        assertInvalidClient(request);
    }

    @Test
    void rejectsConfidentialClientUsingNoneAuthentication() {
        RegisteredClient confidential = RegisteredClient.withId("confidential-id")
                .clientId("public-client")
                .clientName("Web client")
                .clientAuthenticationMethod(ClientAuthenticationMethod.CLIENT_SECRET_BASIC)
                .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
                .authorizationGrantType(AuthorizationGrantType.REFRESH_TOKEN)
                .redirectUri("https://client.example/callback")
                .scope("openid")
                .build();
        when(registeredClientRepository.findByClientId("public-client")).thenReturn(confidential);
        OAuth2ClientAuthenticationToken request = clientAuthentication(Map.of(
                "grant_type", "refresh_token",
                "refresh_token", "rt-1"));

        assertInvalidClient(request);
    }

    @Test
    void ignoresOtherAuthenticationMethods() {
        OAuth2ClientAuthenticationToken request = new OAuth2ClientAuthenticationToken(
                "public-client", ClientAuthenticationMethod.CLIENT_SECRET_BASIC, null,
                Map.of("grant_type", "refresh_token"));

        assertThat(provider.authenticate(request)).isNull();
    }

    @Test
    void supportsClientAuthenticationTokenOnly() {
        assertThat(provider.supports(OAuth2ClientAuthenticationToken.class)).isTrue();
        assertThat(provider.supports(UsernamePasswordAuthenticationToken.class)).isFalse();
    }

    private RegisteredClient publicClient() {
        return RegisteredClient.withId("public-id")
                .clientId("public-client")
                .clientName("Desktop client")
                .clientAuthenticationMethod(ClientAuthenticationMethod.NONE)
                .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
                .authorizationGrantType(AuthorizationGrantType.REFRESH_TOKEN)
                .redirectUri("http://127.0.0.1/callback")
                .scope("openid")
                .build();
    }

    private OAuth2ClientAuthenticationToken clientAuthentication(Map<String, Object> parameters) {
        return new OAuth2ClientAuthenticationToken(
                "public-client", ClientAuthenticationMethod.NONE, null, parameters);
    }

    private void assertInvalidClient(OAuth2ClientAuthenticationToken request) {
        assertThatThrownBy(() -> provider.authenticate(request))
                .isInstanceOfSatisfying(OAuth2AuthenticationException.class, exception ->
                        assertThat(exception.getError().getErrorCode())
                                .isEqualTo(OAuth2ErrorCodes.INVALID_CLIENT));
    }
}
