package com.shyid.common.security;

import com.shyid.common.config.ShyIdProperties;
import com.shyid.common.error.ApiError;
import com.shyid.user.model.User;
import com.shyid.user.service.UserService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Set;
import java.util.UUID;

@Component
public class PasswordChangeRequiredFilter extends OncePerRequestFilter {

    private static final Set<String> ALLOWED_API_PATHS = Set.of(
            "/api/v1/me",
            "/api/v1/me/password",
            "/api/v1/auth/logout",
            "/api/v1/csrf"
    );

    private final UserService userService;
    private final ShyIdProperties properties;
    private final ObjectMapper objectMapper;

    public PasswordChangeRequiredFilter(UserService userService,
                                        ShyIdProperties properties,
                                        ObjectMapper objectMapper) {
        this.userService = userService;
        this.properties = properties;
        this.objectMapper = objectMapper;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain)
            throws ServletException, IOException {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated()
                || "anonymousUser".equals(authentication.getPrincipal())) {
            filterChain.doFilter(request, response);
            return;
        }
        User user = userService.findById(authentication.getName());
        if (user == null || !user.isMustChangePassword()) {
            filterChain.doFilter(request, response);
            return;
        }

        String path = request.getRequestURI();
        if (ALLOWED_API_PATHS.contains(path)) {
            filterChain.doFilter(request, response);
            return;
        }
        if (path.startsWith("/oauth2/") || path.startsWith("/connect/")) {
            String current = request.getRequestURI()
                    + (request.getQueryString() == null ? "" : "?" + request.getQueryString());
            String target = properties.webBaseUrl() + "/change-password?returnTo="
                    + URLEncoder.encode(current, StandardCharsets.UTF_8);
            response.sendRedirect(target);
            return;
        }

        response.setStatus(HttpServletResponse.SC_FORBIDDEN);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");
        response.setHeader("Cache-Control", "no-store");
        objectMapper.writeValue(response.getOutputStream(),
                new ApiError("password_change_required", "请先修改临时密码。",
                        requestId(request)));
    }

    private String requestId(HttpServletRequest request) {
        Object value = request.getAttribute("shyid.requestId");
        return value instanceof String id ? id : UUID.randomUUID().toString();
    }
}
