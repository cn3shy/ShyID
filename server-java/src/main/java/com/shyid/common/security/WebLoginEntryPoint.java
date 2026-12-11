package com.shyid.common.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.savedrequest.RequestCache;
import org.springframework.security.web.savedrequest.SavedRequest;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

/**
 * The SPA lives on its own origin (frontend/backend separation). When an
 * unauthenticated browser request hits the authorization server (typically
 * /oauth2/authorize), send the user to the web origin's /login with the
 * original authorize URL as the redirect target so the SPA can come back.
 */
public class WebLoginEntryPoint implements AuthenticationEntryPoint {

    private final String webBaseUrl;
    private final RequestCache requestCache;

    public WebLoginEntryPoint(String webBaseUrl, RequestCache requestCache) {
        this.webBaseUrl = webBaseUrl;
        this.requestCache = requestCache;
    }

    @Override
    public void commence(HttpServletRequest request, HttpServletResponse response,
                         AuthenticationException authException) throws IOException {
        String target = webBaseUrl + "/login";
        SavedRequest saved = requestCache.getRequest(request, response);
        String redirect = saved != null ? saved.getRedirectUrl() : currentUrl(request);
        if (redirect != null && !redirect.isBlank()) {
            target += "?redirect=" + URLEncoder.encode(redirect, StandardCharsets.UTF_8);
        }
        response.sendRedirect(target);
    }

    private String currentUrl(HttpServletRequest request) {
        StringBuilder url = new StringBuilder(request.getRequestURI());
        String query = request.getQueryString();
        if (query != null && !query.isBlank()) {
            url.append('?').append(query);
        }
        return url.toString();
    }
}
