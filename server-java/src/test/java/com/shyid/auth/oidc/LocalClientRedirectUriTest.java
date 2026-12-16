package com.shyid.auth.oidc;

import org.junit.jupiter.api.Test;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.ClientAuthenticationMethod;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.server.authorization.authentication.OAuth2AuthorizationCodeRequestAuthenticationContext;
import org.springframework.security.oauth2.server.authorization.authentication.OAuth2AuthorizationCodeRequestAuthenticationToken;
import org.springframework.security.oauth2.server.authorization.authentication.OAuth2AuthorizationCodeRequestAuthenticationValidator;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClient;

import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

class LocalClientRedirectUriTest {

    private static final String REGISTERED_URI = "http://127.0.0.1/callback";

    @Test
    void acceptsLoopbackUriWithEphemeralPort() {
        assertThatCode(() -> validate("http://127.0.0.1:43123/callback"))
                .doesNotThrowAnyException();
    }

    @Test
    void rejectsDifferentLoopbackPath() {
        assertThatThrownBy(() -> validate("http://127.0.0.1:43123/other"))
                .isInstanceOf(OAuth2AuthenticationException.class);
    }

    @Test
    void rejectsDifferentHost() {
        assertThatThrownBy(() -> validate("http://127.0.0.2:43123/callback"))
                .isInstanceOf(OAuth2AuthenticationException.class);
    }

    private void validate(String requestedUri) {
        RegisteredClient client = RegisteredClient.withId("internal-id")
                .clientId("desktop-client")
                .clientName("Desktop client")
                .clientAuthenticationMethod(ClientAuthenticationMethod.NONE)
                .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
                .redirectUri(REGISTERED_URI)
                .scope("openid")
                .build();
        OAuth2AuthorizationCodeRequestAuthenticationToken token =
                new OAuth2AuthorizationCodeRequestAuthenticationToken(
                        "/oauth2/authorize", client.getClientId(), mock(Authentication.class),
                        requestedUri, "state", Set.of("openid"), Map.of());
        OAuth2AuthorizationCodeRequestAuthenticationContext context =
                OAuth2AuthorizationCodeRequestAuthenticationContext.with(token)
                        .registeredClient(client)
                        .build();
        OAuth2AuthorizationCodeRequestAuthenticationValidator.DEFAULT_REDIRECT_URI_VALIDATOR
                .accept(context);
    }
}
