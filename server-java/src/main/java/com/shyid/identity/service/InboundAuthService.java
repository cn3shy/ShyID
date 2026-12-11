package com.shyid.identity.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.shyid.admin.mapper.SettingMapper;
import com.shyid.admin.model.Setting;
import com.shyid.common.audit.AuditService;
import com.shyid.common.config.ShyIdProperties;
import com.shyid.common.crypto.HashUtil;
import com.shyid.common.error.ApiException;
import com.shyid.common.security.AbsoluteSessionTimeoutFilter;
import com.shyid.common.security.CsrfSession;
import com.shyid.identity.mapper.UserIdentityMapper;
import com.shyid.identity.model.UserIdentity;
import com.shyid.identity.provider.InboundAuthProvider;
import com.shyid.user.model.User;
import com.shyid.user.model.UserRole;
import com.shyid.user.model.UserStatus;
import com.shyid.user.service.UserService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Inbound identity login and binding (design 4.5). State is single-use in
 * Redis (5 minutes). Matching is by provider id only — never by email.
 * Auto-registration happens exclusively under THIRD_PARTY_AUTO.
 */
@Service
public class InboundAuthService {

    private static final String STATE_PREFIX = "shyid:idp:state:";
    private static final Duration STATE_TTL = Duration.ofMinutes(5);

    private final List<InboundAuthProvider> providers;
    private final UserIdentityMapper identityMapper;
    private final UserService userService;
    private final SettingMapper settingMapper;
    private final ShyIdProperties properties;
    private final StringRedisTemplate redis;
    private final AuditService auditService;
    private final SecurityContextRepository securityContextRepository;

    public InboundAuthService(List<InboundAuthProvider> providers,
                              UserIdentityMapper identityMapper,
                              UserService userService,
                              SettingMapper settingMapper,
                              ShyIdProperties properties,
                              StringRedisTemplate redis,
                              AuditService auditService,
                              SecurityContextRepository securityContextRepository) {
        this.providers = providers;
        this.identityMapper = identityMapper;
        this.userService = userService;
        this.settingMapper = settingMapper;
        this.properties = properties;
        this.redis = redis;
        this.auditService = auditService;
        this.securityContextRepository = securityContextRepository;
    }

    public List<Map.Entry<String, String>> availableProviders() {
        return providers.stream().filter(InboundAuthProvider::isConfigured)
                .map(p -> Map.entry(p.id(), p.displayName()))
                .collect(Collectors.toList());
    }

    private InboundAuthProvider requireProvider(String providerId) {
        return providers.stream()
                .filter(p -> p.id().equals(providerId) && p.isConfigured())
                .findFirst()
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "provider_not_found",
                        "第三方登录方式不可用。"));
    }

    /** Starts the flow; intent=bind carries the logged-in user id in state. */
    public String start(String providerId, String intent, String bindUserId) {
        InboundAuthProvider provider = requireProvider(providerId);
        boolean bind = "bind".equals(intent);
        if (bind && (bindUserId == null || bindUserId.isBlank())) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "unauthorized", "请先登录 ShyID");
        }
        String state = UUID.randomUUID().toString();
        String value = bind ? "bind:" + bindUserId + ":" + providerId
                : "login:" + providerId;
        redis.opsForValue().set(STATE_PREFIX + state, value, STATE_TTL);
        String redirectUri = properties.baseUrl() + "/api/v1/auth/" + providerId + "/callback";
        return provider.authorizationUrl(state, redirectUri);
    }

    /**
     * Completes the flow; returns the web redirect target (/me on login,
     * /security?identity=bound on bind, /login?identity=not_linked otherwise).
     */
    @Transactional
    public String complete(String providerId, String code, String state,
                           HttpServletRequest request, HttpServletResponse response) {
        InboundAuthProvider provider = requireProvider(providerId);
        if (state == null || state.isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "invalid_state", "登录会话已过期，请重试。");
        }
        String stateValue = redis.opsForValue().getAndDelete(STATE_PREFIX + state);
        if (stateValue == null || !stateValue.endsWith(":" + providerId)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "invalid_state", "登录会话无效。");
        }
        boolean bind = stateValue.startsWith("bind:");
        String bindUserId = bind ? stateValue.split(":", 3)[1] : null;

        InboundAuthProvider.ExternalIdentity external = provider.exchange(code,
                properties.baseUrl() + "/api/v1/auth/" + providerId + "/callback");
        Instant now = Instant.now();

        if (bind) {
            if (identityMapper.findByProvider(providerId, external.providerUserId()) != null) {
                throw new ApiException(HttpStatus.CONFLICT, "identity_taken",
                        "这个第三方身份已绑定其他 ShyID。");
            }
            UserIdentity identity = upsert(null, bindUserId, providerId, external, now);
            auditService.record(bindUserId, "identity.linked", "USER_IDENTITY",
                    String.valueOf(identity.getId()), java.util.Map.of("provider", providerId),
                    null);
            return properties.webBaseUrl() + "/security?identity=bound";
        }

        UserIdentity existing = identityMapper.findByProvider(providerId,
                external.providerUserId());
        if (existing != null) {
            User user = userService.requireById(existing.getUserId());
            requireActive(user);
            establishSession(user, request, response);
            auditService.record(user.getId(), "identity.login", "USER_IDENTITY",
                    String.valueOf(existing.getId()), null, ipHash(request));
            return properties.webBaseUrl() + "/me";
        }

        if ("THIRD_PARTY_AUTO".equals(registrationMode())) {
            User user = autoRegister(providerId, external, now);
            UserIdentity identity = upsert(null, user.getId(), providerId, external, now);
            establishSession(user, request, response);
            auditService.record(user.getId(), "identity.autoregistered", "USER_IDENTITY",
                    String.valueOf(identity.getId()), null, ipHash(request));
            return properties.webBaseUrl() + "/me";
        }

        // INVITE_ONLY / CLOSED: never create accounts silently (design 4.5).
        auditService.record(null, "identity.not_linked", "USER_IDENTITY", providerId, null,
                ipHash(request));
        return properties.webBaseUrl() + "/login?identity=not_linked&provider=" + providerId;
    }

    public List<UserIdentity> listMine(String userId) {
        return identityMapper.selectList(new QueryWrapper<UserIdentity>()
                .eq("user_id", userId).orderByDesc("created_at"));
    }

    @Transactional
    public void unlink(String userId, long identityId) {
        UserIdentity identity = identityMapper.selectById(identityId);
        if (identity == null || !identity.getUserId().equals(userId)) {
            throw new ApiException(HttpStatus.NOT_FOUND, "identity_not_found", "没有找到这条绑定。");
        }
        User user = userService.requireById(userId);
        boolean hasPassword = user.getPasswordHash() != null && !user.getPasswordHash().isBlank();
        long bound = identityMapper.selectCount(new QueryWrapper<UserIdentity>()
                .eq("user_id", userId));
        if (!hasPassword && bound <= 1) {
            throw new ApiException(HttpStatus.CONFLICT, "last_login_method",
                    "解绑前请先设置密码或保留其他登录方式。");
        }
        identityMapper.deleteById(identityId);
        auditService.record(userId, "identity.unlinked", "USER_IDENTITY",
                String.valueOf(identityId), java.util.Map.of("provider", identity.getProvider()),
                null);
    }

    // ---------- helpers ----------

    private UserIdentity upsert(Long identityId, String userId, String providerId,
                                InboundAuthProvider.ExternalIdentity external, Instant now) {
        UserIdentity identity;
        if (identityId != null) {
            identity = identityMapper.selectById(identityId);
        } else {
            identity = new UserIdentity();
            identity.setCreatedAt(now);
        }
        identity.setUserId(userId);
        identity.setProvider(providerId);
        identity.setProviderUserId(external.providerUserId());
        identity.setUnionId(external.unionId());
        identity.setDisplayName(external.displayName());
        identity.setAvatarUrl(external.avatarUrl());
        identity.setUpdatedAt(now);
        if (identity.getId() == null) {
            identityMapper.insert(identity);
        } else {
            identityMapper.updateById(identity);
        }
        return identity;
    }

    private String registrationMode() {
        try {
            Setting setting = settingMapper.selectById("registration.mode");
            if (setting == null || setting.value == null) {
                return "INVITE_ONLY";
            }
            return setting.value.trim().replaceAll("^\"|\"$", "");
        } catch (Exception ex) {
            return "INVITE_ONLY";
        }
    }

    private void requireActive(User user) {
        if (!UserStatus.ACTIVE.name().equals(user.getStatus())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "account_disabled", "账户已被禁用。");
        }
    }

    private User autoRegister(String providerId, InboundAuthProvider.ExternalIdentity external,
                              Instant now) {
        String base = external.displayName() == null ? "shy" : external.displayName();
        String username = (base.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_-]", "")
                + "-" + UUID.randomUUID().toString().substring(0, 6));
        username = username.length() > 24 ? username.substring(username.length() - 24) : username;
        User user = new User();
        user.setId(UUID.randomUUID().toString());
        user.setUsername(username);
        user.setDisplayName(external.displayName() == null ? "Shy友"
                : external.displayName().substring(0,
                        Math.min(32, external.displayName().length())));
        user.setPasswordHash(null);
        user.setMustChangePassword(false);
        user.setEmailVerified(false);
        user.setRole(UserRole.USER.name());
        user.setStatus(UserStatus.ACTIVE.name());
        user.setCreatedAt(now);
        user.setUpdatedAt(now);
        user.setAvatarUrl(external.avatarUrl());
        userService.insertExternal(user);
        return user;
    }

    private void establishSession(User user, HttpServletRequest request,
                                  HttpServletResponse response) {
        var principal = userService.toSecurityUser(user);
        var authentication = UsernamePasswordAuthenticationToken
                .authenticated(principal, null, principal.getAuthorities());
        authentication.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
        HttpSession session = request.getSession(true);
        request.changeSessionId();
        boolean admin = UserRole.from(user.getRole()).isAdmin();
        long idle = admin ? properties.adminIdleTimeoutSeconds()
                : properties.userIdleTimeoutSeconds();
        long absolute = admin ? properties.adminAbsoluteTimeoutSeconds()
                : properties.userAbsoluteTimeoutSeconds();
        session.setMaxInactiveInterval((int) Math.min(idle, Integer.MAX_VALUE));
        session.setAttribute(AbsoluteSessionTimeoutFilter.ABSOLUTE_TIMEOUT_ATTRIBUTE, absolute);
        session.setAttribute(
                com.shyid.auth.service.AuthService.LAST_AUTHENTICATION_ATTRIBUTE,
                System.currentTimeMillis());
        session.setAttribute("shyid.ipHash", ipHash(request));
        session.removeAttribute(CsrfSession.ATTRIBUTE);
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(authentication);
        SecurityContextHolder.setContext(context);
        securityContextRepository.saveContext(context, request, response);
        userService.updateLastLogin(user.getId());
    }

    private static String ipHash(HttpServletRequest request) {
        return HashUtil.sha256Hex(request.getRemoteAddr() == null ? "unknown"
                : request.getRemoteAddr());
    }
}
