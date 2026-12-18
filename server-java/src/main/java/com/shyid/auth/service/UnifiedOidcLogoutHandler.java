package com.shyid.auth.service;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.server.authorization.oidc.authentication.OidcLogoutAuthenticationToken;
import org.springframework.security.web.authentication.logout.LogoutHandler;
import org.springframework.stereotype.Component;

@Component
public class UnifiedOidcLogoutHandler implements LogoutHandler {

    private final UnifiedLogoutService unifiedLogoutService;

    public UnifiedOidcLogoutHandler(UnifiedLogoutService unifiedLogoutService) {
        this.unifiedLogoutService = unifiedLogoutService;
    }

    @Override
    public void logout(HttpServletRequest request, HttpServletResponse response,
                       Authentication authentication) {
        String userId = userId(authentication);
        if (userId != null && !userId.isBlank()) {
            unifiedLogoutService.logoutAll(userId, "rp_initiated_logout");
        }
    }

    private String userId(Authentication authentication) {
        if (authentication instanceof OidcLogoutAuthenticationToken token) {
            if (token.getPrincipal() instanceof Authentication principal
                    && principal.isAuthenticated()) {
                return principal.getName();
            }
            if (token.getIdToken() != null) {
                return token.getIdToken().getSubject();
            }
        }
        if (authentication != null && authentication.isAuthenticated()
                && !"anonymousUser".equals(authentication.getPrincipal())) {
            return authentication.getName();
        }
        return null;
    }
}
