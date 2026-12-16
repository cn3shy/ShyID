package com.shyid.auth.oidc;

import com.shyid.app.mapper.AppClientMapper;
import com.shyid.app.mapper.AppMapper;
import com.shyid.app.model.App;
import com.shyid.app.model.AppClient;
import com.shyid.app.service.IdentityScopeService;
import com.shyid.common.error.ApiException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.ClientAuthenticationMethod;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.endpoint.OAuth2ParameterNames;
import org.springframework.security.oauth2.server.authorization.OAuth2Authorization;
import org.springframework.security.oauth2.server.authorization.OAuth2AuthorizationService;
import org.springframework.security.oauth2.server.authorization.OAuth2TokenType;
import org.springframework.security.oauth2.server.authorization.authentication.OAuth2AuthorizationCodeRequestAuthenticationProvider;
import org.springframework.security.oauth2.server.authorization.authentication.OAuth2AuthorizationCodeRequestAuthenticationToken;
import org.springframework.security.oauth2.server.authorization.authentication.OAuth2AuthorizationConsentAuthenticationProvider;
import org.springframework.security.oauth2.server.authorization.authentication.OAuth2AuthorizationConsentAuthenticationToken;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClient;

import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class IdentityScopeAuthorizationValidatorTest {

    private static final String AUTHORIZATION_URI = "https://id.example/oauth2/authorize";
    private static final String CLIENT_ID = "client-id";
    private static final String REDIRECT_URI = "https://app.example/callback";
    private static final String USER_ID = "user-id";

    private OAuth2AuthorizationCodeRequestAuthenticationProvider authorizationRequestProvider;
    private OAuth2AuthorizationConsentAuthenticationProvider authorizationConsentProvider;
    private AppClientMapper appClientMapper;
    private AppMapper appMapper;
    private IdentityScopeService identityScopeService;
    private OAuth2AuthorizationService authorizationService;
    private IdentityScopeAuthorizationValidator validator;
    private TestingAuthenticationToken principal;

    @BeforeEach
    void setUp() {
        authorizationRequestProvider = mock(OAuth2AuthorizationCodeRequestAuthenticationProvider.class);
        authorizationConsentProvider = mock(OAuth2AuthorizationConsentAuthenticationProvider.class);
        appClientMapper = mock(AppClientMapper.class);
        appMapper = mock(AppMapper.class);
        identityScopeService = mock(IdentityScopeService.class);
        authorizationService = mock(OAuth2AuthorizationService.class);
        validator = new IdentityScopeAuthorizationValidator(
                authorizationRequestProvider, authorizationConsentProvider,
                appClientMapper, appMapper, identityScopeService, authorizationService);
        principal = new TestingAuthenticationToken(USER_ID, "credentials");
        principal.setAuthenticated(true);
    }

    @Test
    void supportsAuthorizationRequestAndConsentSubmission() {
        assertThat(validator.supports(OAuth2AuthorizationCodeRequestAuthenticationToken.class)).isTrue();
        assertThat(validator.supports(OAuth2AuthorizationConsentAuthenticationToken.class)).isTrue();
    }

    @Test
    void returnsConsentTokenWhenAuthorizationRequiresConsent() {
        OAuth2AuthorizationCodeRequestAuthenticationToken request = codeRequest();
        OAuth2AuthorizationConsentAuthenticationToken consent = consent(
                "server-state", Set.of("openid", "profile:nickname"), Map.of());
        when(authorizationRequestProvider.authenticate(request)).thenReturn(consent);

        Authentication result = validator.authenticate(request);

        assertThat(result).isSameAs(consent);
        verifyNoInteractions(authorizationConsentProvider);
    }

    @Test
    void submitsConsentThroughConsentProvider() {
        OAuth2AuthorizationConsentAuthenticationToken consent = consent(
                "server-state", Set.of("openid", "profile:nickname"), Map.of());
        OAuth2AuthorizationCodeRequestAuthenticationToken issued = codeRequest();
        when(authorizationConsentProvider.authenticate(consent)).thenReturn(issued);

        Authentication result = validator.authenticate(consent);

        assertThat(result).isSameAs(issued);
        verify(authorizationConsentProvider).authenticate(consent);
        verifyNoInteractions(authorizationRequestProvider);
    }

    @Test
    void savesDeveloperRoleChoiceBeforeSubmittingConsent() {
        OAuth2AuthorizationConsentAuthenticationToken consent = consent(
                "server-state", Set.of("openid", "profile:nickname"), Map.of("app_role", "User"));
        OAuth2Authorization authorization = pendingAuthorization();
        App app = developerOwnedApp();
        when(appClientMapper.findByClientId(CLIENT_ID)).thenReturn(mappedClient(app.id));
        when(appMapper.selectById(app.id)).thenReturn(app);
        when(identityScopeService.canChooseRole(app, USER_ID)).thenReturn(true);
        when(authorizationService.findByToken("server-state", new OAuth2TokenType("state")))
                .thenReturn(authorization);
        OAuth2AuthorizationCodeRequestAuthenticationToken issued = codeRequest();
        when(authorizationConsentProvider.authenticate(consent)).thenReturn(issued);

        Authentication result = validator.authenticate(consent);

        assertThat(result).isSameAs(issued);
        ArgumentCaptor<OAuth2Authorization> captor = ArgumentCaptor.forClass(OAuth2Authorization.class);
        var order = inOrder(authorizationService, authorizationConsentProvider);
        order.verify(authorizationService).save(captor.capture());
        order.verify(authorizationConsentProvider).authenticate(consent);
        Object roleChoice = captor.getValue()
                .getAttribute(IdentityScopeAuthorizationValidator.APP_ROLE_CHOICE_ATTRIBUTE);
        assertThat(roleChoice).isEqualTo("User");
    }

    @Test
    void rejectsRetiredAppRolesScope() {
        OAuth2AuthorizationConsentAuthenticationToken retired = consent(
                "server-state", Set.of("openid", "app_roles"), Map.of());

        assertThatThrownBy(() -> validator.authenticate(retired))
                .isInstanceOfSatisfying(OAuth2AuthenticationException.class, exception ->
                        assertThat(exception.getError().getErrorCode()).isEqualTo("invalid_scope"));
        verifyNoInteractions(authorizationRequestProvider, authorizationConsentProvider);
    }

    @Test
    void rejectsIdentityOutsideScopeBeforeRenderingConsent() {
        OAuth2AuthorizationCodeRequestAuthenticationToken request = codeRequest();
        OAuth2AuthorizationConsentAuthenticationToken consent = consent(
                "server-state", Set.of("openid", "profile:nickname"), Map.of());
        when(authorizationRequestProvider.authenticate(request)).thenReturn(consent);
        App app = new App();
        app.id = "dounai";
        when(appClientMapper.findByClientId(CLIENT_ID)).thenReturn(mappedClient(app.id));
        when(appMapper.selectById(app.id)).thenReturn(app);
        when(identityScopeService.resolve(app, USER_ID))
                .thenThrow(new ApiException(HttpStatus.FORBIDDEN,
                        "identity_not_in_scope", "该 ShyID 不在应用允许的身份范围内。"));

        assertThatThrownBy(() -> validator.authenticate(request))
                .isInstanceOfSatisfying(OAuth2AuthenticationException.class, exception ->
                        assertThat(exception.getError().getErrorCode())
                                .isEqualTo("identity_not_in_scope"));
        verify(authorizationConsentProvider, never()).authenticate(any());
    }

    private OAuth2AuthorizationCodeRequestAuthenticationToken codeRequest() {
        return new OAuth2AuthorizationCodeRequestAuthenticationToken(
                AUTHORIZATION_URI, CLIENT_ID, principal, REDIRECT_URI, "client-state",
                Set.of("openid", "profile:nickname"), Map.of());
    }

    private OAuth2AuthorizationConsentAuthenticationToken consent(
            String state, Set<String> scopes, Map<String, Object> additionalParameters) {
        return new OAuth2AuthorizationConsentAuthenticationToken(
                AUTHORIZATION_URI, CLIENT_ID, principal, state, scopes, additionalParameters);
    }

    private OAuth2Authorization pendingAuthorization() {
        RegisteredClient client = RegisteredClient.withId("registered-client-id")
                .clientId(CLIENT_ID)
                .clientAuthenticationMethod(ClientAuthenticationMethod.NONE)
                .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
                .redirectUri(REDIRECT_URI)
                .build();
        return OAuth2Authorization.withRegisteredClient(client)
                .principalName(USER_ID)
                .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
                .attribute(OAuth2ParameterNames.STATE, "server-state")
                .build();
    }

    private App developerOwnedApp() {
        App app = new App();
        app.id = "dounai";
        app.ownerUserId = USER_ID;
        return app;
    }

    private AppClient mappedClient(String appId) {
        AppClient mapping = new AppClient();
        mapping.clientId = CLIENT_ID;
        mapping.appId = appId;
        return mapping;
    }
}
