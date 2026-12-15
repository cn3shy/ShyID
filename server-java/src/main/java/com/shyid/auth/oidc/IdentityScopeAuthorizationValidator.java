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
        OAuth2AuthorizationCodeRequestAuthenticationToken result =
                (OAuth2AuthorizationCodeRequestAuthenticationToken) delegate.authenticate(authentication);
        validateScope(result, (OAuth2AuthorizationCodeRequestAuthenticationToken) authentication);
        return result;
    }

    @Override
    public boolean supports(Class<?> authenticationType) {
        return OAuth2AuthorizationCodeRequestAuthenticationToken.class.isAssignableFrom(authenticationType);
    }

    private void validateScope(OAuth2AuthorizationCodeRequestAuthenticationToken result,
                               OAuth2AuthorizationCodeRequestAuthenticationToken request) {
        if (result != null && !result.isAuthenticated()) {
            return;
        }
        Authentication principal = (Authentication) (result == null
                ? request.getPrincipal() : result.getPrincipal());
        if (principal == null || !principal.isAuthenticated()) {
            return;
        }
        AppClient mapping = appClientMapper.findByClientId(request.getClientId());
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
