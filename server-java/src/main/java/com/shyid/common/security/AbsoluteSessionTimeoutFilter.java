package com.shyid.common.security;

import com.shyid.common.config.ShyIdProperties;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * Spring Session only enforces idle timeout. This filter enforces the absolute
 * lifetime; the per-login value is written as a session attribute so admin
 * sessions can use a shorter limit.
 */
public class AbsoluteSessionTimeoutFilter extends OncePerRequestFilter {

    public static final String ABSOLUTE_TIMEOUT_ATTRIBUTE = "shyid.absoluteTimeoutSeconds";

    private final long defaultTimeoutSeconds;

    public AbsoluteSessionTimeoutFilter(ShyIdProperties properties) {
        this.defaultTimeoutSeconds = properties.userAbsoluteTimeoutSeconds();
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        HttpSession session = request.getSession(false);
        if (session != null && isExpired(session)) {
            session.invalidate();
            SecurityContextHolder.clearContext();
        }
        filterChain.doFilter(request, response);
    }

    private boolean isExpired(HttpSession session) {
        long limit = defaultTimeoutSeconds;
        Object configured = session.getAttribute(ABSOLUTE_TIMEOUT_ATTRIBUTE);
        if (configured instanceof Number number) {
            limit = number.longValue();
        }
        long createdAt = session.getCreationTime();
        return createdAt > 0 && System.currentTimeMillis() - createdAt > limit * 1000L;
    }
}
