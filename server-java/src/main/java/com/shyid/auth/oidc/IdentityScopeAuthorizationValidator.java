package com.shyid.auth.oidc;

import com.shyid.app.mapper.AppClientMapper;
import com.shyid.app.mapper.AppMapper;
import com.shyid.app.model.App;
import com.shyid.app.model.AppClient;
import com.shyid.app.service.IdentityScopeService;
import com.shyid.common.error.ApiException;
import org.springframework.security.authentication.AuthenticationProvider;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.server.authorization.authentication.OAuth2AuthorizationCodeRequestAuthenticationProvider;
import org.springframework.security.oauth2.server.authorization.authentication.OAuth2AuthorizationCodeRequestAuthenticationToken;
import org.springframework.security.oauth2.server.authorization.authentication.OAuth2AuthorizationConsentAuthenticationToken;
import org.springframework.stereotype.Component;

@Component
public class IdentityScopeAuthorizationValidator implements AuthenticationProvider {

    private final OAuth2AuthorizationCodeRequestAuthenticationProvider delegate;
    private final AppClientMapper appClientMapper;
    private final AppMapper appMapper;
    private final IdentityScopeService identityScopeService;

    public IdentityScopeAuthorizationValidator(OAuth2AuthorizationCodeRequestAuthenticationProvider delegate,
                                               AppClientMapper appClientMapper,
                                               AppMapper appMapper,
                                               IdentityScopeService identityScopeService) {
        this.delegate = delegate;
        this.appClientMapper = appClientMapper;
        this.appMapper = appMapper;
        this.identityScopeService = identityScopeService;
    }

    @Override
    public Authentication authenticate(Authentication authentication) {
        Authentication result = delegate.authenticate(authentication);
        if (result instanceof OAuth2AuthorizationConsentAuthenticationToken consent) {
            validateScope(asAuthentication(consent.getPrincipal()), consent.getClientId());
            return consent;
        }
        if (result instanceof OAuth2AuthorizationCodeRequestAuthenticationToken codeRequest) {
            validateScope(asAuthentication(codeRequest.getPrincipal()), codeRequest.getClientId());
            return codeRequest;
        }
        return result;
    }

    private Authentication asAuthentication(Object principal) {
        return principal instanceof Authentication authentication ? authentication : null;
    }

    @Override
    public boolean supports(Class<?> authenticationType) {
        return OAuth2AuthorizationCodeRequestAuthenticationToken.class.isAssignableFrom(authenticationType);
    }

    private void validateScope(Authentication principal, String clientId) {
        if (principal == null || !principal.isAuthenticated()) {
            return;
        }
        AppClient mapping = appClientMapper.findByClientId(clientId);
        App app = mapping == null ? null : appMapper.selectById(mapping.appId);
        if (app == null) {
            return;
        }
        try {
            identityScopeService.resolve(app, principal.getName());
        } catch (ApiException exception) {
            throw new OAuth2AuthenticationException(new OAuth2Error(
                    exception.getCode(), exception.getMessage(), null));
        }
    }
}
