package com.shyid.auth.oidc;

import com.shyid.app.mapper.AppClientMapper;
import com.shyid.app.mapper.AppMapper;
import com.shyid.app.model.App;
import com.shyid.app.model.AppClient;
import com.shyid.user.mapper.UserMapper;
import com.shyid.user.model.User;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.oidc.endpoint.OidcParameterNames;
import org.springframework.security.oauth2.server.authorization.OAuth2TokenType;
import org.springframework.security.oauth2.server.authorization.token.JwtEncodingContext;
import org.springframework.security.oauth2.server.authorization.token.OAuth2TokenCustomizer;

@Configuration
public class OidcTokenCustomizer {

    @Bean
    OAuth2TokenCustomizer<JwtEncodingContext> jwtCustomizer(AppClientMapper appClientMapper,
                                                            AppMapper appMapper,
                                                            UserMapper userMapper) {
        return context -> {
            OAuth2TokenType tokenType = context.getTokenType();
            if (tokenType == null) {
                return;
            }

            AppClient mapping = appClientMapper.findByClientId(
                    context.getRegisteredClient().getClientId());
            if (mapping == null || !mapping.enabled) {
                throw new OAuth2AuthenticationException(new OAuth2Error(
                        "invalid_client", "OIDC client has no active app mapping", null));
            }
            App app = appMapper.selectById(mapping.appId);
            if (app == null || !"ACTIVE".equals(app.status)) {
                throw new OAuth2AuthenticationException(new OAuth2Error(
                        "invalid_client", "OIDC app is disabled", null));
            }
            context.getClaims().claim("app_id", mapping.appId);

            if (!OidcParameterNames.ID_TOKEN.equals(tokenType.getValue())
                    && !OAuth2TokenType.ACCESS_TOKEN.equals(tokenType)) {
                return;
            }

            Authentication principal = context.getPrincipal();
            User user = principal == null ? null : userMapper.selectById(principal.getName());
            if (user == null) {
                return;
            }

            if (OidcParameterNames.ID_TOKEN.equals(tokenType.getValue())) {
                context.getClaims().claim("preferred_username", user.getUsername());
                context.getClaims().claim("name", user.getDisplayName());
                if (context.getAuthorizedScopes().contains("profile") && user.getAvatarUrl() != null) {
                    context.getClaims().claim("picture", user.getAvatarUrl());
                }
                if (context.getAuthorizedScopes().contains("email")
                        && user.getEmail() != null) {
                    context.getClaims().claim("email", user.getEmail());
                    context.getClaims().claim("email_verified", user.isEmailVerified());
                }
            }
        };
    }
}
