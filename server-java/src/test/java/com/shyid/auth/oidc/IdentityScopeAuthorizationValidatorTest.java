package com.shyid.auth.oidc;

import com.shyid.app.mapper.AppClientMapper;
import com.shyid.app.mapper.AppMapper;
import com.shyid.app.mapper.AppMembershipMapper;
import com.shyid.app.model.App;
import com.shyid.app.model.AppClient;
import com.shyid.app.service.IdentityScopeService;
import com.shyid.common.error.ApiException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.server.authorization.OAuth2AuthorizationService;
import org.springframework.security.oauth2.server.authorization.authentication.OAuth2AuthorizationCodeRequestAuthenticationProvider;
import org.springframework.security.oauth2.server.authorization.authentication.OAuth2AuthorizationConsentAuthenticationToken;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class IdentityScopeAuthorizationValidatorTest {

    private static final String CLIENT_ID = "client-id";

    private OAuth2AuthorizationCodeRequestAuthenticationProvider delegate;
    private IdentityScopeAuthorizationValidator validator;
    private TestingAuthenticationToken principal;
    private OAuth2AuthorizationConsentAuthenticationToken consentToken;

    @BeforeEach
    void setUp() {
        delegate = mock(OAuth2AuthorizationCodeRequestAuthenticationProvider.class);
        validator = new IdentityScopeAuthorizationValidator(
                delegate, mock(AppClientMapper.class), mock(AppMapper.class),
                mock(IdentityScopeService.class), mock(OAuth2AuthorizationService.class));
        principal = new TestingAuthenticationToken("user-id", "credentials");
        principal.setAuthenticated(true);
        consentToken = new OAuth2AuthorizationConsentAuthenticationToken(
                "authorization-uri", CLIENT_ID, principal, "state", Set.of("profile"), null);
    }

    @Test
    void returnsConsentTokenWhenAuthorizationRequiresConsent() {
        when(delegate.authenticate(consentToken)).thenReturn(consentToken);

        Authentication result = validator.authenticate(consentToken);

        assertThat(result).isSameAs(consentToken);
    }

    @Test
    void supportsConsentSubmissionAuthentication() {
        assertThat(validator.supports(OAuth2AuthorizationConsentAuthenticationToken.class)).isTrue();
    }

    @Test
    void rejectsRetiredAppRolesScope() {
        OAuth2AuthorizationConsentAuthenticationToken retired =
                new OAuth2AuthorizationConsentAuthenticationToken(
                        "authorization-uri", CLIENT_ID, principal, "state",
                        Set.of("openid", "app_roles"), null);
        when(delegate.authenticate(retired)).thenReturn(retired);

        assertThatThrownBy(() -> validator.authenticate(retired))
                .isInstanceOfSatisfying(OAuth2AuthenticationException.class, exception ->
                        assertThat(exception.getError().getErrorCode()).isEqualTo("invalid_scope"));
    }

    @Test
    void rejectsIdentityOutsideScopeBeforeRenderingConsent() {
        IdentityScopeService identityScopeService = mock(IdentityScopeService.class);
        AppClientMapper appClientMapper = mock(AppClientMapper.class);
        AppMapper appMapper = mock(AppMapper.class);
        validator = new IdentityScopeAuthorizationValidator(
                delegate, appClientMapper, appMapper,
                identityScopeService, mock(OAuth2AuthorizationService.class));
        when(delegate.authenticate(consentToken)).thenReturn(consentToken);

        AppClient mapping = new AppClient();
        mapping.clientId = CLIENT_ID;
        mapping.appId = "fengplus";
        when(appClientMapper.findByClientId(CLIENT_ID)).thenReturn(mapping);
        App app = new App();
        app.id = "fengplus";
        when(appMapper.selectById("fengplus")).thenReturn(app);
        when(identityScopeService.resolve(app, "user-id"))
                .thenThrow(new ApiException(HttpStatus.FORBIDDEN,
                        "identity_not_in_scope", "该 ShyID 不在应用允许的身份范围内。"));

        assertThatThrownBy(() -> validator.authenticate(consentToken))
                .isInstanceOfSatisfying(OAuth2AuthenticationException.class, exception ->
                        assertThat(exception.getError().getErrorCode())
                                .isEqualTo("identity_not_in_scope"));
    }
}


