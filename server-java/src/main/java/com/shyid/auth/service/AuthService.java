package com.shyid.auth.service;

import com.shyid.auth.dto.ChangePasswordRequest;
import com.shyid.auth.dto.LoginRequest;
import com.shyid.auth.dto.LoginResponse;
import com.shyid.auth.dto.MeResponse;
import com.shyid.auth.mfa.service.MfaService;
import com.shyid.common.audit.AuditService;
import com.shyid.common.config.ShyIdProperties;
import com.shyid.common.crypto.HashUtil;
import com.shyid.common.error.ApiException;
import com.shyid.common.security.AbsoluteSessionTimeoutFilter;
import com.shyid.common.security.CsrfSession;
import com.shyid.common.security.RecentAuthenticationGuard;
import com.shyid.user.model.User;
import com.shyid.user.model.UserRole;
import com.shyid.user.service.UserService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.savedrequest.RequestCache;
import org.springframework.security.web.savedrequest.SavedRequest;
import org.springframework.session.FindByIndexNameSessionRepository;
import org.springframework.session.Session;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.Map;

@Service
public class AuthService {

    private static final String LAST_AUTHENTICATION_ATTRIBUTE =
            RecentAuthenticationGuard.LAST_AUTHENTICATION_ATTRIBUTE;

    private static final String MFA_TICKET_PREFIX = "shyid:mfa:ticket:";
    private static final String MFA_TICKET_FAIL_PREFIX = "shyid:mfa:ticket:fail:";
    private static final Duration MFA_TICKET_TTL = Duration.ofMinutes(5);
    private static final int MFA_TICKET_MAX_ATTEMPTS = 5;

    private final AuthenticationManager authenticationManager;
    private final SecurityContextRepository securityContextRepository;
    private final UserService userService;
    private final AuditService auditService;
    private final ShyIdProperties properties;
    private final FindByIndexNameSessionRepository<? extends Session> sessionRepository;
    private final RequestCache requestCache;
    private final MfaService mfaService;
    private final StringRedisTemplate redisTemplate;

    public AuthService(AuthenticationManager authenticationManager,
                       SecurityContextRepository securityContextRepository,
                       UserService userService,
                       AuditService auditService,
                       ShyIdProperties properties,
                       FindByIndexNameSessionRepository<? extends Session> sessionRepository,
                       RequestCache requestCache,
                       MfaService mfaService,
                       StringRedisTemplate redisTemplate) {
        this.authenticationManager = authenticationManager;
        this.securityContextRepository = securityContextRepository;
        this.userService = userService;
        this.auditService = auditService;
        this.properties = properties;
        this.sessionRepository = sessionRepository;
        this.requestCache = requestCache;
        this.mfaService = mfaService;
        this.redisTemplate = redisTemplate;
    }

    public LoginResponse login(LoginRequest request, HttpServletRequest httpRequest,
                               HttpServletResponse httpResponse) {
        String ipHash = ipHash(httpRequest.getRemoteAddr());
        UsernamePasswordAuthenticationToken token =
                UsernamePasswordAuthenticationToken.unauthenticated(
                        request.username().trim(), request.password());
        token.setDetails(new WebAuthenticationDetailsSource().buildDetails(httpRequest));
        Authentication authentication;
        try {
            authentication = authenticationManager.authenticate(token);
        } catch (AuthenticationException exception) {
            auditService.record(null, "user.login_failed", "USER", null, null, ipHash);
            throw exception;
        }

        org.springframework.security.core.userdetails.User principal =
                (org.springframework.security.core.userdetails.User) authentication.getPrincipal();
        User dbUser = userService.requireById(principal.getUsername());

        if (mfaService.isEnabled(dbUser.getId())) {
            boolean viaTicket = request.mfaTicket() != null && !request.mfaTicket().isBlank();
            boolean viaCode = request.totp() != null && !request.totp().isBlank();
            if (viaTicket) {
                verifyTicket(dbUser.getId(), request.mfaTicket(), request.totp());
            } else if (viaCode) {
                if (!mfaService.verifyLoginCode(dbUser.getId(), request.totp())) {
                    throw new ApiException(HttpStatus.UNAUTHORIZED, "mfa_invalid_code",
                            "验证码不正确。");
                }
            } else {
                String ticket = createTicket(dbUser.getId());
                return LoginResponse.challenge(ticket);
            }
        }

        HttpSession session = httpRequest.getSession(true);
        httpRequest.changeSessionId();
        boolean admin = UserRole.from(dbUser.getRole()).isAdmin();
        long idleSeconds = admin ? properties.adminIdleTimeoutSeconds() : properties.userIdleTimeoutSeconds();
        long absoluteSeconds = admin
                ? properties.adminAbsoluteTimeoutSeconds() : properties.userAbsoluteTimeoutSeconds();
        session.setMaxInactiveInterval((int) Math.min(idleSeconds, Integer.MAX_VALUE));
        session.setAttribute(AbsoluteSessionTimeoutFilter.ABSOLUTE_TIMEOUT_ATTRIBUTE, absoluteSeconds);
        session.setAttribute(LAST_AUTHENTICATION_ATTRIBUTE, System.currentTimeMillis());
        session.setAttribute("shyid.ipHash", ipHash);
        String userAgent = httpRequest.getHeader("User-Agent");
        if (userAgent != null && !userAgent.isBlank()) {
            session.setAttribute("shyid.userAgent",
                    userAgent.length() > 200 ? userAgent.substring(0, 200) : userAgent);
        }
        // Force the SPA to fetch a new CSRF token after login / session rotation.
        session.removeAttribute(CsrfSession.ATTRIBUTE);

        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(authentication);
        SecurityContextHolder.setContext(context);
        securityContextRepository.saveContext(context, httpRequest, httpResponse);

        userService.updateLastLogin(dbUser.getId());
        auditService.record(dbUser.getId(), "user.login", "USER", dbUser.getId(), null, ipHash);

        SavedRequest savedRequest = requestCache.getRequest(httpRequest, httpResponse);
        String returnTo = savedRequest == null ? null : safeReturnTo(savedRequest.getRedirectUrl());
        if (savedRequest != null) {
            requestCache.removeRequest(httpRequest, httpResponse);
        }
        return LoginResponse.complete(
                userService.toMe(userService.requireById(dbUser.getId())), returnTo);
    }

    private String createTicket(String userId) {
        try {
            String ticket = java.util.UUID.randomUUID().toString();
            redisTemplate.opsForValue().set(MFA_TICKET_PREFIX + ticket, userId, MFA_TICKET_TTL);
            return ticket;
        } catch (org.springframework.data.redis.RedisConnectionFailureException ex) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "mfa_unavailable",
                    "两步验证服务暂不可用，请稍后再试。");
        }
    }

    private void verifyTicket(String userId, String ticket, String code) {
        try {
            String storedUserId = redisTemplate.opsForValue()
                    .getAndDelete(MFA_TICKET_PREFIX + ticket);
            if (storedUserId == null) {
                throw new ApiException(HttpStatus.UNAUTHORIZED, "mfa_challenge_invalid",
                        "两步验证会话已过期，请重新登录。");
            }
            if (!storedUserId.equals(userId)) {
                throw new ApiException(HttpStatus.UNAUTHORIZED, "mfa_challenge_invalid",
                        "两步验证会话无效，请重新登录。");
            }
            String attempts = redisTemplate.opsForValue()
                    .get(MFA_TICKET_FAIL_PREFIX + ticket);
            if (attempts != null && Integer.parseInt(attempts) >= MFA_TICKET_MAX_ATTEMPTS) {
                throw new ApiException(HttpStatus.UNAUTHORIZED, "mfa_challenge_invalid",
                        "两步验证会话已过期，请重新登录。");
            }
            if (code == null || code.isBlank() || !mfaService.verifyLoginCode(userId, code)) {
                redisTemplate.opsForValue().increment(MFA_TICKET_FAIL_PREFIX + ticket);
                redisTemplate.expire(MFA_TICKET_FAIL_PREFIX + ticket, MFA_TICKET_TTL);
                throw new ApiException(HttpStatus.UNAUTHORIZED, "mfa_invalid_code", "验证码不正确。");
            }
        } catch (ApiException exception) {
            throw exception;
        } catch (org.springframework.data.redis.RedisConnectionFailureException ex) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "mfa_unavailable",
                    "两步验证服务暂不可用，请稍后再试。");
        }
    }

    private String safeReturnTo(String redirectUrl) {
        if (redirectUrl == null || redirectUrl.isBlank()) {
            return null;
        }
        if (redirectUrl.startsWith("/") && !redirectUrl.startsWith("//")) {
            return isSpaReturnTo(redirectUrl) ? redirectUrl : null;
        }
        try {
            java.net.URI uri = java.net.URI.create(redirectUrl);
            String path = uri.getRawPath();
            if (path == null || !path.startsWith("/") || path.startsWith("//")
                    || !isSpaReturnTo(path)) {
                return null;
            }
            String query = uri.getRawQuery();
            return query == null ? path : path + "?" + query;
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    private boolean isSpaReturnTo(String path) {
        return !path.startsWith("/api/")
                && !path.startsWith("/login")
                && !path.startsWith("/register")
                && !path.startsWith("/oauth2/consent");
    }

    public void logout(HttpServletRequest request, HttpServletResponse response) {
        HttpSession session = request.getSession(false);
        if (session != null) {
            session.invalidate();
        }
        SecurityContextHolder.clearContext();
        ResponseCookie cookie = ResponseCookie.from(properties.cookieName(), "")
                .path("/")
                .maxAge(0)
                .httpOnly(true)
                .secure(properties.cookieSecure())
                .sameSite("Lax")
                .build();
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
    }

    public MeResponse me(String userId) {
        return userService.toMe(userService.requireById(userId));
    }

    public void changePassword(String userId, ChangePasswordRequest request,
                               HttpServletRequest httpRequest) {
        userService.changePassword(userId, request, ipHash(httpRequest.getRemoteAddr()));
        revokeOtherSessions(userId, httpRequest);
        HttpSession session = httpRequest.getSession(false);
        if (session != null) {
            session.setAttribute(LAST_AUTHENTICATION_ATTRIBUTE, System.currentTimeMillis());
        }
    }

    private void revokeOtherSessions(String userId, HttpServletRequest request) {
        HttpSession current = request.getSession(false);
        String currentId = current == null ? null : current.getId();
        Map<String, ? extends Session> sessions = sessionRepository.findByPrincipalName(userId);
        sessions.keySet().stream()
                .filter(id -> !id.equals(currentId))
                .forEach(sessionRepository::deleteById);
    }

    private String ipHash(String remoteAddress) {
        return HashUtil.sha256Hex(remoteAddress == null ? "unknown" : remoteAddress);
    }
}
