package com.shyid.integration.service;

import com.shyid.app.mapper.AppMapper;
import com.shyid.app.mapper.UserConsentMapper;
import com.shyid.app.model.App;
import com.shyid.common.audit.AuditService;
import com.shyid.common.error.ApiException;
import com.shyid.common.ratelimit.RateLimitService;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.Objects;

/**
 * Shared guard for internal API calls. The token is already signature- and
 * scope-checked by the security chain; this service enforces the app_id
 * claim semantics (design 4.4 / 9.5): the token-bound app wins, path
 * parameters must match it, per-client rate limits apply, and consent-gated
 * reads verify the user actually authorized the app.
 */
@Service
public class InternalGuardService {

    private static final Duration WINDOW = Duration.ofMinutes(1);
    private static final int CALLS_PER_MINUTE = 600;

    private final AppMapper appMapper;
    private final UserConsentMapper userConsentMapper;
    private final RateLimitService rateLimitService;
    private final AuditService auditService;

    public InternalGuardService(AppMapper appMapper,
                                UserConsentMapper userConsentMapper,
                                RateLimitService rateLimitService,
                                AuditService auditService) {
        this.appMapper = appMapper;
        this.userConsentMapper = userConsentMapper;
        this.rateLimitService = rateLimitService;
        this.auditService = auditService;
    }

    /** Extracts the token-bound app_id and applies the per-client rate limit. */
    public String requireClientId(Jwt jwt, String path) {
        String clientId = jwt.getSubject();
        if (clientId == null || clientId.isBlank()) {
            throw unauthorized();
        }
        if (!rateLimitService.tryAcquire("internal", clientId, CALLS_PER_MINUTE, WINDOW)) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "too_many_requests",
                    "调用太频繁，请稍后再试。");
        }
        auditService.record(null, "internal.api", "CLIENT", clientId, path, null);
        return clientId;
    }

    public String requireAppId(Jwt jwt) {
        Object claim = jwt.getClaim("app_id");
        if (claim == null || claim.toString().isBlank()) {
            throw unauthorized();
        }
        return claim.toString();
    }

    /** Path-supplied app ids must equal the token-bound app_id (design 9.5). */
    public String requireAppIdMatch(Jwt jwt, String pathAppId) {
        String tokenAppId = requireAppId(jwt);
        if (!Objects.equals(tokenAppId, pathAppId)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "app_mismatch",
                    "token 与请求的应用不一致。");
        }
        return requireActiveApp(tokenAppId).id;
    }

    public App requireActiveApp(String appId) {
        App app = appMapper.selectById(appId);
        if (app == null || !"ACTIVE".equals(app.status)) {
            throw new ApiException(HttpStatus.NOT_FOUND, "app_not_found", "应用不可用。");
        }
        return app;
    }

    /**
     * Consent hard constraint (design 6.3): the user must have authorized the
     * app at least once. FIRST_PARTY apps may opt out via apps.settings.
     */
    public void requireUserAuthorized(Jwt jwt, String appId, String userId) {
        App app = requireActiveApp(appId);
        if ("FIRST_PARTY".equals(app.type) && allowUnauthorized(app)) {
            return;
        }
        if (userConsentMapper.countConsents(appId, userId) == 0) {
            auditService.record(null, "internal.user_not_authorized", "APP", appId,
                    userId, null);
            throw new ApiException(HttpStatus.FORBIDDEN, "user_not_authorized",
                    "用户未授权该应用访问其数据。");
        }
    }

    private boolean allowUnauthorized(App app) {
        if (app.settings == null || app.settings.isBlank()) {
            return false;
        }
        try {
            var root = new tools.jackson.databind.json.JsonMapper()
                    .readTree(app.settings);
            var api = root.get("api");
            return api != null && api.has("allow_unauthorized")
                    && api.get("allow_unauthorized").asBoolean(false);
        } catch (Exception ex) {
            return false;
        }
    }

    private static ApiException unauthorized() {
        return new ApiException(HttpStatus.UNAUTHORIZED, "invalid_token",
                "内部接口令牌无效。");
    }
}
