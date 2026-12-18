package com.shyid.auth.service;

import com.shyid.auth.dto.LoginRequest;
import com.shyid.auth.dto.LoginResponse;
import com.shyid.auth.dto.MeResponse;
import com.shyid.auth.dto.MfaLoginResponse;
import com.shyid.auth.mfa.dto.MfaSetupResponse;
import com.shyid.auth.mfa.service.MfaService;
import com.shyid.auth.security.AuthenticationPolicyService;
import com.shyid.auth.security.ShyIdAuthenticationDetails;
import com.shyid.common.audit.AuditService;
import com.shyid.common.config.ShyIdProperties;
import com.shyid.common.crypto.HashUtil;
import com.shyid.common.error.ApiException;
import com.shyid.common.security.AbsoluteSessionTimeoutFilter;
import com.shyid.common.security.CsrfSession;
import com.shyid.common.security.RecentAuthenticationGuard;
import com.shyid.common.security.StepUpAuthorizationFilter;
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

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class AuthService {

    public static final String LAST_AUTHENTICATION_ATTRIBUTE =
            RecentAuthenticationGuard.LAST_AUTHENTICATION_ATTRIBUTE;
    public static final String AUTH_METHODS_ATTRIBUTE = "shyid.authMethods";
    public static final String ACR_ATTRIBUTE = "shyid.acr";

    private static final String MFA_TICKET_PREFIX = "shyid:mfa:ticket:";
    private static final String MFA_ENROLLMENT_PREFIX = "shyid:mfa:enrollment:";
    private static final Duration MFA_TICKET_TTL = Duration.ofMinutes(10);
    private static final String SINGLE_FACTOR_ACR = "urn:shyid:acr:single_factor";
    private static final String MFA_ACR = "urn:shyid:acr:mfa";
    private static final String PHISHING_RESISTANT_ACR =
            "urn:shyid:acr:phishing_resistant";

    private final AuthenticationManager authenticationManager;
    private final SecurityContextRepository securityContextRepository;
    private final UserService userService;
    private final AuditService auditService;
    private final ShyIdProperties properties;
    private final FindByIndexNameSessionRepository<? extends Session> sessionRepository;
    private final RequestCache requestCache;
    private final MfaService mfaService;
    private final AuthenticationPolicyService policyService;
    private final StringRedisTemplate redisTemplate;
    private final UnifiedLogoutService unifiedLogoutService;

    public AuthService(AuthenticationManager authenticationManager,
                       SecurityContextRepository securityContextRepository,
                       UserService userService,
                       AuditService auditService,
                       ShyIdProperties properties,
                       FindByIndexNameSessionRepository<? extends Session> sessionRepository,
                       RequestCache requestCache,
                       MfaService mfaService,
                       AuthenticationPolicyService policyService,
                       StringRedisTemplate redisTemplate,
                       UnifiedLogoutService unifiedLogoutService) {
        this.authenticationManager = authenticationManager;
        this.securityContextRepository = securityContextRepository;
        this.userService = userService;
        this.auditService = auditService;
        this.properties = properties;
        this.sessionRepository = sessionRepository;
        this.requestCache = requestCache;
        this.mfaService = mfaService;
        this.policyService = policyService;
        this.redisTemplate = redisTemplate;
        this.unifiedLogoutService = unifiedLogoutService;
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
        List<String> baseMethods = List.of("pwd");
        String requiredAcr = requiredAcr(httpRequest);
        if (StepUpAuthorizationFilter.ACR_PHISHING_RESISTANT.equals(requiredAcr)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "phishing_resistant_required",
                    "这个应用要求使用 Passkey 登录。");
        }

        if (mfaService.isEnabled(dbUser.getId())) {
            String ticketValue = request.mfaTicket();
            if (ticketValue == null || ticketValue.isBlank()) {
                return LoginResponse.challenge(issueTicket("verify", dbUser.getId(),
                        baseMethods, null));
            }
            TicketData ticket = redeemTicket(ticketValue, "verify", dbUser.getId());
            MfaService.MfaVerification verification =
                    mfaService.verifyLoginCodeDetailed(dbUser.getId(), request.totp());
            if (!verification.valid()) {
                throw new ApiException(HttpStatus.UNAUTHORIZED, "mfa_invalid_code",
                        "验证码不正确。");
            }
            List<String> methods = appendMethod(ticket.methods(), verification.method());
            return completeSession(dbUser, authentication, httpRequest, httpResponse,
                    methods, ticket.returnTo(), ipHash);
        }

        if (policyService.requiresAdminMfa(dbUser)
                || needsMfaEnrollment(requiredAcr)) {
            return LoginResponse.enrollmentRequired(issueTicket("enroll", dbUser.getId(),
                    baseMethods, null), null);
        }

        return completeSession(dbUser, authentication, httpRequest, httpResponse,
                baseMethods, null, ipHash);
    }

    public MfaSetupResponse setupForcedEnrollment(String ticketValue) {
        TicketData ticket = inspectTicket(ticketValue, "enroll");
        requireActive(ticket.userId());
        String cached = redisTemplate.opsForValue().get(MFA_ENROLLMENT_PREFIX + ticket.userId());
        if (cached != null && !cached.isBlank()) {
            String[] parts = cached.split("\\n", -1);
            if (parts.length == 2) {
                return new MfaSetupResponse(parts[0], parts[1]);
            }
        }
        MfaSetupResponse setup = mfaService.setup(ticket.userId());
        redisTemplate.opsForValue().set(MFA_ENROLLMENT_PREFIX + ticket.userId(),
                setup.secret() + "\n" + setup.otpauthUri(), MFA_TICKET_TTL);
        return setup;
    }

    public MfaLoginResponse completeForcedEnrollment(String ticketValue, String code,
                                                     HttpServletRequest request,
                                                     HttpServletResponse response) {
        String ipHash = ipHash(request.getRemoteAddr());
        TicketData ticket = inspectTicket(ticketValue, "enroll");
        User user = requireActive(ticket.userId());
        List<String> recoveryCodes = mfaService.enable(user.getId(), code);
        redeemTicket(ticketValue, "enroll", user.getId());
        redisTemplate.delete(MFA_ENROLLMENT_PREFIX + user.getId());
        List<String> methods = appendMethod(ticket.methods(), "otp");
        LoginResponse login = completeSession(user, authenticationFor(user), request, response,
                methods, ticket.returnTo(), ipHash);
        return new MfaLoginResponse(login, recoveryCodes);
    }

    /**
     * Returns a login URL when an inbound identity still needs TOTP verification
     * or forced enrollment. Returns null when the caller may complete the session.
     */
    public String inboundChallengeRedirect(User user, HttpServletRequest request) {
        String requiredAcr = requiredAcr(request);
        if (StepUpAuthorizationFilter.ACR_PHISHING_RESISTANT.equals(requiredAcr)) {
            return properties.webBaseUrl() + "/login#error=phishing_resistant_required";
        }
        if (mfaService.isEnabled(user.getId())) {
            return webLoginFragment("mfaTicket",
                    issueTicket("verify", user.getId(), List.of("federated"), "/me"));
        }
        if (policyService.requiresAdminMfa(user) || needsMfaEnrollment(requiredAcr)) {
            return webLoginFragment("enrollTicket",
                    issueTicket("enroll", user.getId(), List.of("federated"), "/me"));
        }
        return null;
    }

    public MeResponse completeExternalSession(User user, HttpServletRequest request,
                                              HttpServletResponse response, String returnTo) {
        LoginResponse login = completeSession(user, authenticationFor(user), request, response,
                List.of("federated"), returnTo, ipHash(request.getRemoteAddr()));
        return login.user();
    }

    public LoginResponse completePasskeySession(User user, HttpServletRequest request,
                                                HttpServletResponse response) {
        LoginResponse login = completeSession(user, authenticationFor(user), request, response,
                List.of("passkey", "hwk", "user"), null, ipHash(request.getRemoteAddr()));
        auditService.record(user.getId(), "passkey.login", "USER", user.getId(), null,
                ipHash(request.getRemoteAddr()));
        return login;
    }

    private LoginResponse completeSession(User user,
                                          Authentication sourceAuthentication,
                                          HttpServletRequest request,
                                          HttpServletResponse response,
                                          List<String> methods,
                                          String preferredReturnTo,
                                          String ipHash) {
        HttpSession session = request.getSession(true);
        request.changeSessionId();
        boolean admin = UserRole.from(user.getRole()).isAdmin();
        long idleSeconds = admin
                ? properties.adminIdleTimeoutSeconds() : properties.userIdleTimeoutSeconds();
        long absoluteSeconds = admin
                ? properties.adminAbsoluteTimeoutSeconds() : properties.userAbsoluteTimeoutSeconds();
        session.setMaxInactiveInterval((int) Math.min(idleSeconds, Integer.MAX_VALUE));
        session.setAttribute(AbsoluteSessionTimeoutFilter.ABSOLUTE_TIMEOUT_ATTRIBUTE, absoluteSeconds);

        Instant now = Instant.now();
        String acr = acrFor(methods);
        ShyIdAuthenticationDetails details = new ShyIdAuthenticationDetails(
                now, methods, acr, session.getId());
        UsernamePasswordAuthenticationToken authentication =
                UsernamePasswordAuthenticationToken.authenticated(
                        sourceAuthentication.getPrincipal(),
                        sourceAuthentication.getCredentials(),
                        sourceAuthentication.getAuthorities());
        authentication.setDetails(details);

        session.setAttribute(LAST_AUTHENTICATION_ATTRIBUTE, now.toEpochMilli());
        session.setAttribute(AUTH_METHODS_ATTRIBUTE, methods);
        session.setAttribute(ACR_ATTRIBUTE, acr);
        session.setAttribute("shyid.ipHash", ipHash);
        String userAgent = request.getHeader("User-Agent");
        if (userAgent != null && !userAgent.isBlank()) {
            session.setAttribute("shyid.userAgent",
                    userAgent.length() > 200 ? userAgent.substring(0, 200) : userAgent);
        }
        session.removeAttribute(CsrfSession.ATTRIBUTE);

        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(authentication);
        SecurityContextHolder.setContext(context);
        securityContextRepository.saveContext(context, request, response);

        userService.updateLastLogin(user.getId());
        auditService.record(user.getId(), "user.login", "USER", user.getId(),
                Map.of("methods", methods, "acr", acr), ipHash);

        String returnTo = preferredReturnTo;
        SavedRequest savedRequest = requestCache.getRequest(request, response);
        if (returnTo == null && savedRequest != null) {
            returnTo = safeReturnTo(savedRequest.getRedirectUrl());
        }
        if (savedRequest != null) {
            requestCache.removeRequest(request, response);
        }
        return LoginResponse.complete(
                userService.toMe(userService.requireById(user.getId())), returnTo);
    }

    private Authentication authenticationFor(User user) {
        org.springframework.security.core.userdetails.User principal =
                userService.toSecurityUser(user);
        return UsernamePasswordAuthenticationToken.authenticated(
                principal, null, principal.getAuthorities());
    }

    private String issueTicket(String kind, String userId, List<String> methods,
                               String returnTo) {
        try {
            String ticket = UUID.randomUUID().toString();
            String encodedReturn = returnTo == null ? "" : Base64.getUrlEncoder()
                    .withoutPadding()
                    .encodeToString(returnTo.getBytes(StandardCharsets.UTF_8));
            String value = kind + "\n" + userId + "\n"
                    + String.join(",", methods) + "\n" + encodedReturn;
            redisTemplate.opsForValue().set(MFA_TICKET_PREFIX + ticket, value, MFA_TICKET_TTL);
            return ticket;
        } catch (org.springframework.data.redis.RedisConnectionFailureException ex) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "mfa_unavailable",
                    "两步验证服务暂不可用，请稍后再试。");
        }
    }

    private TicketData inspectTicket(String ticket, String expectedKind) {
        if (ticket == null || ticket.isBlank()) {
            throw invalidTicket();
        }
        try {
            String value = redisTemplate.opsForValue().get(MFA_TICKET_PREFIX + ticket.trim());
            return parseTicket(value, expectedKind, null);
        } catch (ApiException exception) {
            throw exception;
        } catch (org.springframework.data.redis.RedisConnectionFailureException ex) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "mfa_unavailable",
                    "两步验证服务暂不可用，请稍后再试。");
        }
    }

    private TicketData redeemTicket(String ticket, String expectedKind, String expectedUserId) {
        if (ticket == null || ticket.isBlank()) {
            throw invalidTicket();
        }
        try {
            String value = redisTemplate.opsForValue()
                    .getAndDelete(MFA_TICKET_PREFIX + ticket.trim());
            return parseTicket(value, expectedKind, expectedUserId);
        } catch (ApiException exception) {
            throw exception;
        } catch (org.springframework.data.redis.RedisConnectionFailureException ex) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "mfa_unavailable",
                    "两步验证服务暂不可用，请稍后再试。");
        }
    }

    private TicketData parseTicket(String value, String expectedKind, String expectedUserId) {
        if (value == null) {
            throw invalidTicket();
        }
        String[] parts = value.split("\\n", -1);
        if (parts.length != 4 || !expectedKind.equals(parts[0])
                || (expectedUserId != null && !expectedUserId.equals(parts[1]))) {
            throw invalidTicket();
        }
        List<String> methods = parts[2].isBlank() ? List.of()
                : List.of(parts[2].split(","));
        String returnTo = null;
        if (!parts[3].isBlank()) {
            returnTo = new String(Base64.getUrlDecoder().decode(parts[3]),
                    StandardCharsets.UTF_8);
        }
        return new TicketData(parts[1], methods, returnTo);
    }

    private ApiException invalidTicket() {
        return new ApiException(HttpStatus.UNAUTHORIZED, "mfa_challenge_invalid",
                "登录验证会话已过期，请重新登录。");
    }

    private User requireActive(String userId) {
        User user = userService.findById(userId);
        if (user == null || !"ACTIVE".equals(user.getStatus())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "account_disabled",
                    "账户不存在或已被禁用。");
        }
        return user;
    }

    private static List<String> appendMethod(List<String> methods, String method) {
        List<String> result = new ArrayList<>(methods);
        if (method != null && !method.isBlank() && !result.contains(method)) {
            result.add(method);
        }
        return List.copyOf(result);
    }

    private static String acrFor(List<String> methods) {
        if (methods.stream().anyMatch(method ->
                List.of("hwk", "swk", "passkey").contains(method))) {
            return PHISHING_RESISTANT_ACR;
        }
        if (methods.stream().anyMatch(method ->
                List.of("otp", "recovery").contains(method))) {
            return MFA_ACR;
        }
        return SINGLE_FACTOR_ACR;
    }

    private String webLoginFragment(String key, String ticket) {
        return properties.webBaseUrl() + "/login#" + key + "=" + ticket;
    }

    private String requiredAcr(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        Object value = session == null ? null
                : session.getAttribute(StepUpAuthorizationFilter.REQUIRED_ACR_ATTRIBUTE);
        return value instanceof String acr ? acr : null;
    }

    private static boolean needsMfaEnrollment(String requiredAcr) {
        return StepUpAuthorizationFilter.ACR_MFA.equals(requiredAcr)
                || StepUpAuthorizationFilter.ACR_PHISHING_RESISTANT.equals(requiredAcr);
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
                && !path.startsWith("/oauth2/consent")
                && !path.startsWith("/oauth2/device-consent");
    }

    public void logout(HttpServletRequest request, HttpServletResponse response) {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.isAuthenticated()
                && !"anonymousUser".equals(authentication.getPrincipal())) {
            unifiedLogoutService.logoutAll(authentication.getName(), "user_logout");
        }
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

    public void changePassword(String userId, com.shyid.auth.dto.ChangePasswordRequest request,
                               HttpServletRequest httpRequest) {
        userService.changePassword(userId, request, ipHash(httpRequest.getRemoteAddr()));
        revokeOtherSessions(userId, httpRequest);
        refreshRecentAuthentication(httpRequest);
    }

    private void revokeOtherSessions(String userId, HttpServletRequest request) {
        HttpSession current = request.getSession(false);
        String currentId = current == null ? null : current.getId();
        Map<String, ? extends Session> sessions = sessionRepository.findByPrincipalName(userId);
        sessions.keySet().stream()
                .filter(id -> !id.equals(currentId))
                .forEach(sessionRepository::deleteById);
    }

    private void refreshRecentAuthentication(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        if (session == null) {
            return;
        }
        Instant now = Instant.now();
        session.setAttribute(LAST_AUTHENTICATION_ATTRIBUTE, now.toEpochMilli());
        Object methodValue = session.getAttribute(AUTH_METHODS_ATTRIBUTE);
        List<String> methods = methodValue instanceof List<?> values
                ? values.stream().map(String::valueOf).toList() : List.of("pwd");
        String acr = acrFor(methods);
        session.setAttribute(ACR_ATTRIBUTE, acr);
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null) {
            UsernamePasswordAuthenticationToken refreshed =
                    UsernamePasswordAuthenticationToken.authenticated(
                            authentication.getPrincipal(),
                            authentication.getCredentials(),
                            authentication.getAuthorities());
            refreshed.setDetails(new ShyIdAuthenticationDetails(
                    now, methods, acr, session.getId()));
            SecurityContextHolder.getContext().setAuthentication(refreshed);
        }
    }

    private String ipHash(String remoteAddress) {
        return HashUtil.sha256Hex(remoteAddress == null ? "unknown" : remoteAddress);
    }

    private record TicketData(String userId, List<String> methods, String returnTo) {
    }
}
