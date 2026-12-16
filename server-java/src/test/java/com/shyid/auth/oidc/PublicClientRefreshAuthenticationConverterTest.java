package com.shyid.auth.oidc;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.core.ClientAuthenticationMethod;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2ErrorCodes;
import org.springframework.security.oauth2.server.authorization.authentication.OAuth2ClientAuthenticationToken;
import org.springframework.security.oauth2.server.authorization.settings.AuthorizationServerSettings;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PublicClientRefreshAuthenticationConverterTest {

    private final PublicClientRefreshAuthenticationConverter converter =
            new PublicClientRefreshAuthenticationConverter(
                    AuthorizationServerSettings.builder().issuer("https://id.example").build());

    @Test
    void convertsRefreshRequestWithoutClientSecret() {
        MockHttpServletRequest request = post("/oauth2/token");
        request.addParameter("grant_type", "refresh_token");
        request.addParameter("client_id", "public-client");
        request.addParameter("refresh_token", "rt-1");

        Authentication authentication = converter.convert(request);

        assertThat(authentication).isInstanceOf(OAuth2ClientAuthenticationToken.class);
        OAuth2ClientAuthenticationToken clientAuthentication =
                (OAuth2ClientAuthenticationToken) authentication;
        assertThat(clientAuthentication.getClientAuthenticationMethod())
                .isEqualTo(ClientAuthenticationMethod.NONE);
        assertThat(clientAuthentication.getPrincipal()).isEqualTo("public-client");
        assertThat(clientAuthentication.getAdditionalParameters())
                .containsEntry("grant_type", "refresh_token")
                .containsEntry("refresh_token", "rt-1")
                .doesNotContainKey("client_id");
    }

    @Test
    void convertsRevocationRequestWithoutClientSecret() {
        MockHttpServletRequest request = post("/oauth2/revoke");
        request.addParameter("client_id", "public-client");
        request.addParameter("token", "rt-1");
        request.addParameter("token_type_hint", "refresh_token");

        Authentication authentication = converter.convert(request);

        assertThat(authentication).isInstanceOf(OAuth2ClientAuthenticationToken.class);
        OAuth2ClientAuthenticationToken clientAuthentication =
                (OAuth2ClientAuthenticationToken) authentication;
        assertThat(clientAuthentication.getClientAuthenticationMethod())
                .isEqualTo(ClientAuthenticationMethod.NONE);
        assertThat(clientAuthentication.getAdditionalParameters())
                .containsEntry("token", "rt-1")
                .containsEntry("token_type_hint", "refresh_token");
    }

    @Test
    void ignoresAuthorizationCodePkceRequest() {
        MockHttpServletRequest request = post("/oauth2/token");
        request.addParameter("grant_type", "authorization_code");
        request.addParameter("code", "code-1");
        request.addParameter("client_id", "public-client");
        request.addParameter("code_verifier", "verifier-1");

        assertThat(converter.convert(request)).isNull();
    }

    @Test
    void ignoresNonRefreshTokenGrant() {
        MockHttpServletRequest request = post("/oauth2/token");
        request.addParameter("grant_type", "client_credentials");
        request.addParameter("client_id", "public-client");

        assertThat(converter.convert(request)).isNull();
    }

    @Test
    void ignoresOtherEndpoints() {
        MockHttpServletRequest introspect = post("/oauth2/introspect");
        introspect.addParameter("client_id", "public-client");
        introspect.addParameter("token", "at-1");
        MockHttpServletRequest device = post("/oauth2/device_authorization");
        device.addParameter("client_id", "public-client");

        assertThat(converter.convert(introspect)).isNull();
        assertThat(converter.convert(device)).isNull();
    }

    @Test
    void ignoresRequestsWithExplicitAuthenticationMaterial() {
        MockHttpServletRequest basic = post("/oauth2/token");
        basic.addHeader(HttpHeaders.AUTHORIZATION, "Basic abc");
        basic.addParameter("grant_type", "refresh_token");
        basic.addParameter("client_id", "public-client");

        MockHttpServletRequest secretPost = post("/oauth2/token");
        secretPost.addParameter("grant_type", "refresh_token");
        secretPost.addParameter("client_id", "public-client");
        secretPost.addParameter("client_secret", "secret");

        MockHttpServletRequest assertion = post("/oauth2/token");
        assertion.addParameter("grant_type", "refresh_token");
        assertion.addParameter("client_id", "public-client");
        assertion.addParameter("client_assertion", "assertion");

        assertThat(converter.convert(basic)).isNull();
        assertThat(converter.convert(secretPost)).isNull();
        assertThat(converter.convert(assertion)).isNull();
    }

    @Test
    void rejectsMissingOrDuplicateClientId() {
        MockHttpServletRequest missing = post("/oauth2/token");
        missing.addParameter("grant_type", "refresh_token");
        missing.addParameter("refresh_token", "rt-1");

        MockHttpServletRequest duplicate = post("/oauth2/revoke");
        duplicate.addParameter("token", "rt-1");
        duplicate.addParameter("client_id", "public-client");
        duplicate.addParameter("client_id", "other-client");

        assertInvalidRequest(missing);
        assertInvalidRequest(duplicate);
    }

    @Test
    void ignoresNonPostRequest() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/oauth2/token");
        request.setContentType(MediaType.APPLICATION_FORM_URLENCODED_VALUE);
        request.addParameter("grant_type", "refresh_token");
        request.addParameter("client_id", "public-client");

        assertThat(converter.convert(request)).isNull();
    }

    @Test
    void usesConfiguredEndpointPaths() {
        PublicClientRefreshAuthenticationConverter customConverter =
                new PublicClientRefreshAuthenticationConverter(AuthorizationServerSettings.builder()
                        .issuer("https://id.example")
                        .tokenEndpoint("/custom/token")
                        .tokenRevocationEndpoint("/custom/revoke")
                        .build());
        MockHttpServletRequest request = post("/custom/token");
        request.addParameter("grant_type", "refresh_token");
        request.addParameter("client_id", "public-client");

        assertThat(customConverter.convert(request)).isInstanceOf(OAuth2ClientAuthenticationToken.class);
        assertThat(converter.convert(request)).isNull();
    }

    private static MockHttpServletRequest post(String path) {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", path);
        request.setContentType(MediaType.APPLICATION_FORM_URLENCODED_VALUE);
        return request;
    }

    private void assertInvalidRequest(MockHttpServletRequest request) {
        assertThatThrownBy(() -> converter.convert(request))
                .isInstanceOfSatisfying(OAuth2AuthenticationException.class, exception ->
                        assertThat(exception.getError().getErrorCode())
                                .isEqualTo(OAuth2ErrorCodes.INVALID_REQUEST));
    }
}
