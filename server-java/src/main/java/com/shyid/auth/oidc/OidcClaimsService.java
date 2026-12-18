package com.shyid.auth.oidc;

import com.shyid.app.mapper.AppClientMapper;
import com.shyid.app.mapper.AppMapper;
import com.shyid.app.model.App;
import com.shyid.app.model.AppClient;
import com.shyid.app.service.IdentityScopeService;
import com.shyid.common.config.ShyIdProperties;
import com.shyid.common.error.ApiException;
import com.shyid.auth.security.ShyIdAuthenticationDetails;
import com.shyid.user.mapper.UserMapper;
import com.shyid.user.model.User;
import com.shyid.user.model.UserStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.oidc.OidcUserInfo;
import org.springframework.security.oauth2.server.authorization.OAuth2Authorization;
import org.springframework.security.oauth2.server.authorization.OAuth2TokenType;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClient;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClientRepository;
import org.springframework.security.oauth2.server.authorization.oidc.authentication.OidcUserInfoAuthenticationContext;
import org.springframework.security.oauth2.server.authorization.token.JwtEncodingContext;
import org.springframework.security.oauth2.server.authorization.token.OAuth2TokenCustomizer;
import org.springframework.stereotype.Service;

import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
public class OidcClaimsService {

    private final AppClientMapper appClientMapper;
    private final AppMapper appMapper;
    private final UserMapper userMapper;
    private final IdentityScopeService identityScopeService;
    private final RegisteredClientRepository registeredClientRepository;
    private final ShyIdProperties properties;

    public OidcClaimsService(AppClientMapper appClientMapper,
                             AppMapper appMapper,
                             UserMapper userMapper,
                             IdentityScopeService identityScopeService,
                             RegisteredClientRepository registeredClientRepository,
                             ShyIdProperties properties) {
        this.appClientMapper = appClientMapper;
        this.appMapper = appMapper;
        this.userMapper = userMapper;
        this.identityScopeService = identityScopeService;
        this.registeredClientRepository = registeredClientRepository;
        this.properties = properties;
    }

    public OAuth2TokenCustomizer<JwtEncodingContext> tokenCustomizer() {
        return context -> {
            OAuth2TokenType tokenType = context.getTokenType();
            if (tokenType == null) {
                return;
            }
            App app = requireApp(context.getRegisteredClient().getClientId());
            context.getClaims().claim("app_id", app.id);

            Authentication principal = context.getPrincipal();
            User user = principal == null ? null : userMapper.selectById(principal.getName());
            if (user == null) {
                return;
            }
            requireActive(user);
            addAuthenticationClaims(context.getClaims(), principal,
                    context.getAuthorization());
            IdentityScopeService.ScopeAccess access = requireScope(app, user.getId());
            String role = effectiveRole(access,
                    context.getAuthorization() == null ? null
                    : context.getAuthorization().getAttribute(IdentityScopeAuthorizationValidator.APP_ROLE_CHOICE_ATTRIBUTE));
            context.getClaims().claim("identity_scope", access.scopeAppId());
            Set<String> scopes = context.getAuthorizedScopes();
            if (grantsNickname(scopes)) {
                context.getClaims().claim("preferred_username", user.getUsername());
                context.getClaims().claim("name", user.getDisplayName());
            }
            if (grantsAvatar(scopes) && user.getAvatarUrl() != null) {
                context.getClaims().claim("picture", absoluteAvatarUrl(user));
            }
            if (scopes.contains("email") && user.getEmail() != null) {
                context.getClaims().claim("email", user.getEmail());
                context.getClaims().claim("email_verified", user.isEmailVerified());
            }
            if (access.restricted()) {
                // 单个字符串身份（Admin / User），避免集合类型进入授权元数据序列化。
                context.getClaims().claim("role", role);
            }
        };
    }

    private void addAuthenticationClaims(org.springframework.security.oauth2.jwt.JwtClaimsSet.Builder claims,
                                         Authentication principal,
                                         OAuth2Authorization authorization) {
        ShyIdAuthenticationDetails details = detailsOf(principal);
        if (details == null && authorization != null) {
            Object stored = authorization.getAttribute(java.security.Principal.class.getName());
            if (stored instanceof Authentication auth) {
                details = detailsOf(auth);
            }
        }
        Authentication current = SecurityContextHolder.getContext().getAuthentication();
        if (details == null && current != null) {
            details = detailsOf(current);
        }
        if (details != null) {
            claims.claim("auth_time", Date.from(details.authenticatedAt()));
            claims.claim("acr", details.acr());
            claims.claim("amr", List.copyOf(details.methods()));
            if (details.sessionId() != null && !details.sessionId().isBlank()) {
                claims.claim("sid", details.sessionId());
            }
            return;
        }
        claims.claim("acr", "urn:shyid:acr:single_factor");
        claims.claim("amr", List.of("pwd"));
    }

    private static ShyIdAuthenticationDetails detailsOf(Authentication authentication) {
        if (authentication == null) {
            return null;
        }
        Object details = authentication.getDetails();
        return details instanceof ShyIdAuthenticationDetails value ? value : null;
    }

    public java.util.function.Function<OidcUserInfoAuthenticationContext, OidcUserInfo> userInfoMapper() {
        return context -> {
            OAuth2Authorization authorization = context.getAuthorization();
            // 注意：authorization.getRegisteredClientId() 是客户端内部 id（UUID），
            // 必须先解析出 RegisteredClient 再拿 client_id 字符串，才能在 app_clients 表命中映射。
            RegisteredClient client = registeredClientRepository.findById(authorization.getRegisteredClientId());
            if (client == null) {
                throw new OAuth2AuthenticationException(new OAuth2Error(
                        "invalid_client", "OIDC client not found", null));
            }
            App app = requireApp(client.getClientId());
            User user = userMapper.selectById(authorization.getPrincipalName());
            requireActive(user);
            IdentityScopeService.ScopeAccess access = requireScope(app, user.getId());
            Set<String> scopes = authorization.getAuthorizedScopes();
            Map<String, Object> claims = new LinkedHashMap<>();
            claims.put("sub", user.getId());
            if (grantsNickname(scopes)) {
                claims.put("preferred_username", user.getUsername());
                claims.put("name", user.getDisplayName());
            }
            if (grantsAvatar(scopes) && user.getAvatarUrl() != null) {
                claims.put("picture", absoluteAvatarUrl(user));
            }
            if (scopes.contains("email") && user.getEmail() != null) {
                claims.put("email", user.getEmail());
                claims.put("email_verified", user.isEmailVerified());
            }
            claims.put("identity_scope", access.scopeAppId());
            if (access.restricted()) {
                claims.put("role", effectiveRole(access,
                        authorization.getAttribute(IdentityScopeAuthorizationValidator.APP_ROLE_CHOICE_ATTRIBUTE)));
            }
            return OidcUserInfo.builder().claims(target -> target.putAll(claims)).build();
        };
    }

    /** Dev 在授权页选择 Admin/User 时优先；否则使用默认映射。 */
    private static String effectiveRole(IdentityScopeService.ScopeAccess access, Object choice) {
        if (choice instanceof String value) {
            if (IdentityScopeService.ROLE_ADMIN.equalsIgnoreCase(value)) {
                return IdentityScopeService.ROLE_ADMIN;
            }
            if (IdentityScopeService.ROLE_USER.equalsIgnoreCase(value)) {
                return IdentityScopeService.ROLE_USER;
            }
        }
        return access.role();
    }

    /** profile 是聚合 scope；profile:nickname / profile:avatar 为细粒度拆分。 */
    private static boolean grantsNickname(Set<String> scopes) {
        return scopes.contains("profile:nickname");
    }

    private static boolean grantsAvatar(Set<String> scopes) {
        return scopes.contains("profile:avatar");
    }

    private String absoluteAvatarUrl(User user) {
        String relative = user.getAvatarUrl();
        if (relative == null || relative.isBlank()) {
            return null;
        }
        String base = properties.baseUrl() == null ? "" : properties.baseUrl().replaceAll("/+$", "");
        if (user.getAvatarUpdatedAt() != null) {
            relative = relative + "?v=" + user.getAvatarUpdatedAt().toEpochMilli();
        }
        return base + relative;
    }

    private App requireApp(String clientId) {
        AppClient mapping = appClientMapper.findByClientId(clientId);
        if (mapping == null || !mapping.enabled) {
            throw new OAuth2AuthenticationException(new OAuth2Error(
                    "invalid_client", "OIDC client has no active app mapping", null));
        }
        App app = appMapper.selectById(mapping.appId);
        if (app == null || !"ACTIVE".equals(app.status)) {
            throw new OAuth2AuthenticationException(new OAuth2Error(
                    "invalid_client", "OIDC app is disabled", null));
        }
        return app;
    }

    private void requireActive(User user) {
        if (user == null || !UserStatus.ACTIVE.name().equals(user.getStatus())) {
            throw new OAuth2AuthenticationException(new OAuth2Error(
                    "invalid_grant", "User is not active", null));
        }
    }

    private IdentityScopeService.ScopeAccess requireScope(App app, String userId) {
        try {
            return identityScopeService.resolve(app, userId);
        } catch (ApiException exception) {
            throw new OAuth2AuthenticationException(new OAuth2Error(
                    exception.getCode(), exception.getMessage(), null));
        }
    }
}
