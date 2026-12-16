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
import org.springframework.security.oauth2.server.authorization.OAuth2Authorization;
import org.springframework.security.oauth2.server.authorization.OAuth2AuthorizationService;
import org.springframework.security.oauth2.server.authorization.authentication.OAuth2AuthorizationCodeRequestAuthenticationProvider;
import org.springframework.security.oauth2.server.authorization.authentication.OAuth2AuthorizationCodeRequestAuthenticationToken;
import org.springframework.security.oauth2.server.authorization.authentication.OAuth2AuthorizationConsentAuthenticationToken;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.function.Function;

import jakarta.servlet.http.HttpServletRequest;

@Component
public class IdentityScopeAuthorizationValidator implements AuthenticationProvider {

    /** 存进 OAuth2Authorization attributes 的身份选择键。 */
    public static final String APP_ROLE_CHOICE_ATTRIBUTE = "app_role_choice";

    private final OAuth2AuthorizationCodeRequestAuthenticationProvider delegate;
    private final AppClientMapper appClientMapper;
    private final AppMapper appMapper;
    private final IdentityScopeService identityScopeService;
    private final OAuth2AuthorizationService authorizationService;

    public IdentityScopeAuthorizationValidator(OAuth2AuthorizationCodeRequestAuthenticationProvider delegate,
                                               AppClientMapper appClientMapper,
                                               AppMapper appMapper,
                                               IdentityScopeService identityScopeService,
                                               OAuth2AuthorizationService authorizationService) {
        this.delegate = delegate;
        this.appClientMapper = appClientMapper;
        this.appMapper = appMapper;
        this.identityScopeService = identityScopeService;
        this.authorizationService = authorizationService;
    }

    @Override
    public Authentication authenticate(Authentication authentication) {
        Authentication result = delegate.authenticate(authentication);
        if (result instanceof OAuth2AuthorizationConsentAuthenticationToken consent) {
            rejectRetiredScopes(consent.getScopes());
            validateScope(asAuthentication(consent.getPrincipal()), consent.getClientId());
            captureAppRoleChoice(consent);
            return consent;
        }
        if (result instanceof OAuth2AuthorizationCodeRequestAuthenticationToken codeRequest) {
            rejectRetiredScopes(codeRequest.getScopes());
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
        return OAuth2AuthorizationCodeRequestAuthenticationToken.class.isAssignableFrom(authenticationType)
                || OAuth2AuthorizationConsentAuthenticationToken.class.isAssignableFrom(authenticationType);
    }

    private void rejectRetiredScopes(java.util.Set<String> scopes) {
        if (scopes != null && scopes.contains("app_roles")) {
            throw new OAuth2AuthenticationException(new OAuth2Error(
                    "invalid_scope", "不支持的应用权限：app_roles", null));
        }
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

    /**
     * 归属应用的全局 Developer 可在授权确认页选择本次登录以 Admin 或 User 身份进入；
     * 选择保存在本次授权记录中，签发 access_token / userinfo 时读取。
     */
    private void captureAppRoleChoice(OAuth2AuthorizationConsentAuthenticationToken consent) {
        Authentication principal = asAuthentication(consent.getPrincipal());
        if (principal == null || !principal.isAuthenticated()) {
            return;
        }
        String choice = currentRequest() == null ? null
                : currentRequest().getParameter("app_role");
        if (choice == null || choice.isBlank()) {
            return;
        }
        choice = choice.trim();
        boolean admin = "Admin".equalsIgnoreCase(choice);
        boolean user = "User".equalsIgnoreCase(choice);
        if (!admin && !user) {
            return;
        }
        if (!isDeveloperOwner(principal.getName(), consent.getClientId())) {
            return;
        }
        OAuth2Authorization authorization = authorizationService.findByToken(
                consent.getState(), new org.springframework.security.oauth2.server.authorization.OAuth2TokenType(org.springframework.security.oauth2.core.endpoint.OAuth2ParameterNames.STATE));
        if (authorization == null) {
            return;
        }
        OAuth2Authorization updated = OAuth2Authorization.from(authorization)
                .attribute(APP_ROLE_CHOICE_ATTRIBUTE, admin ? "Admin" : "User")
                .build();
        authorizationService.save(updated);
    }

    private boolean isDeveloperOwner(String userId, String clientId) {
        AppClient mapping = appClientMapper.findByClientId(clientId);
        App app = mapping == null ? null : appMapper.selectById(mapping.appId);
        return app != null && identityScopeService.canChooseRole(app, userId);
    }

    private static HttpServletRequest currentRequest() {
        if (RequestContextHolder.getRequestAttributes()
                instanceof ServletRequestAttributes attributes) {
            return attributes.getRequest();
        }
        return null;
    }
}




