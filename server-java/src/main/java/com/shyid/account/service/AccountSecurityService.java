package com.shyid.account.service;

import com.shyid.account.dto.EmailVerificationResponse;
import com.shyid.account.mapper.AccountActionTokenMapper;
import com.shyid.account.model.AccountActionToken;
import com.shyid.auth.dto.MeResponse;
import com.shyid.auth.service.SessionService;
import com.shyid.auth.service.UserAuthorizationCleanup;
import com.shyid.auth.service.UnifiedLogoutService;
import com.shyid.common.audit.AuditService;
import com.shyid.common.config.ShyIdProperties;
import com.shyid.common.crypto.HashUtil;
import com.shyid.common.error.ApiException;
import com.shyid.common.mail.AccountMailSender;
import com.shyid.common.ratelimit.RateLimitService;
import com.shyid.user.mapper.UserMapper;
import com.shyid.user.model.User;
import com.shyid.user.model.UserStatus;
import com.shyid.user.service.UserService;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Locale;

@Service
public class AccountSecurityService {

    public static final String VERIFY_EMAIL = "VERIFY_EMAIL";
    public static final String CHANGE_EMAIL = "CHANGE_EMAIL";
    public static final String RESET_PASSWORD = "RESET_PASSWORD";

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final Duration EMAIL_TOKEN_TTL = Duration.ofMinutes(30);
    private static final Duration PASSWORD_TOKEN_TTL = Duration.ofMinutes(15);

    private final AccountActionTokenMapper tokenMapper;
    private final UserMapper userMapper;
    private final UserService userService;
    private final PasswordEncoder passwordEncoder;
    private final AccountMailSender mailSender;
    private final RateLimitService rateLimitService;
    private final SessionService sessionService;
    private final UserAuthorizationCleanup authorizationCleanup;
    private final UnifiedLogoutService unifiedLogoutService;
    private final AuditService auditService;
    private final ShyIdProperties properties;

    public AccountSecurityService(AccountActionTokenMapper tokenMapper,
                                  UserMapper userMapper,
                                  UserService userService,
                                  PasswordEncoder passwordEncoder,
                                  AccountMailSender mailSender,
                                  RateLimitService rateLimitService,
                                  SessionService sessionService,
                                  UserAuthorizationCleanup authorizationCleanup,
                                  UnifiedLogoutService unifiedLogoutService,
                                  AuditService auditService,
                                  ShyIdProperties properties) {
        this.tokenMapper = tokenMapper;
        this.userMapper = userMapper;
        this.userService = userService;
        this.passwordEncoder = passwordEncoder;
        this.mailSender = mailSender;
        this.rateLimitService = rateLimitService;
        this.sessionService = sessionService;
        this.authorizationCleanup = authorizationCleanup;
        this.unifiedLogoutService = unifiedLogoutService;
        this.auditService = auditService;
        this.properties = properties;
    }

    @Transactional
    public MeResponse requestEmailChange(String userId, String rawEmail, String ipHash) {
        String email = normalizeEmail(rawEmail);
        User user = requireActiveUser(userId);
        if (email.equalsIgnoreCase(user.getEmail()) && user.isEmailVerified()) {
            throw new ApiException(HttpStatus.CONFLICT, "email_unchanged",
                    "这个邮箱已经验证并绑定到当前账号。");
        }
        User owner = userMapper.findByEmail(email);
        if (owner != null && !owner.getId().equals(userId)) {
            throw new ApiException(HttpStatus.CONFLICT, "email_taken",
                    "这个邮箱已用于其他 ShyID 账号。");
        }
        if (!rateLimitService.tryAcquire("email-change:user", userId, 5,
                Duration.ofMinutes(15))
                || !rateLimitService.tryAcquire("email-change:ip", ipHash, 10,
                Duration.ofMinutes(15))) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "rate_limited",
                    "操作太频繁，请稍后再试。");
        }
        ensureMailConfigured();

        Instant now = Instant.now();
        String purpose = user.getEmail() == null || user.getEmail().isBlank()
                ? VERIFY_EMAIL : CHANGE_EMAIL;
        tokenMapper.expirePending(userId, VERIFY_EMAIL, now);
        tokenMapper.expirePending(userId, CHANGE_EMAIL, now);
        String rawToken = issueToken(userId, purpose, email, ipHash, EMAIL_TOKEN_TTL, now);
        String link = properties.webBaseUrl() + "/verify-email#token=" + rawToken;
        mailSender.sendRequired(email, "验证你的 ShyID 邮箱",
                """
                你正在为 ShyID 账号 @%s 验证邮箱。

                请在 30 分钟内打开以下链接：
                %s

                如果不是你本人操作，请忽略这封邮件。""".formatted(user.getUsername(), link));
        auditService.record(userId, "email.verification_requested", "USER", userId,
                null, ipHash);
        return userService.toMe(user);
    }

    @Transactional
    public EmailVerificationResponse confirmEmail(String rawToken, String ipHash) {
        if (!rateLimitService.tryAcquire("email-confirm:ip", ipHash, 20,
                Duration.ofMinutes(15))) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "rate_limited",
                    "操作太频繁，请稍后再试。");
        }
        AccountActionToken token = requireToken(rawToken, VERIFY_EMAIL, CHANGE_EMAIL);
        User user = requireActiveUser(token.getUserId());
        String email = normalizeEmail(token.getTargetEmail());
        User owner = userMapper.findByEmail(email);
        if (owner != null && !owner.getId().equals(user.getId())) {
            throw new ApiException(HttpStatus.CONFLICT, "email_taken",
                    "这个邮箱已用于其他 ShyID 账号。");
        }
        consumeToken(token);

        String previousEmail = user.isEmailVerified() ? user.getEmail() : null;
        Instant now = Instant.now();
        user.setEmail(email);
        user.setEmailVerified(true);
        user.setEmailVerifiedAt(now);
        user.setUpdatedAt(now);
        userMapper.updateById(user);
        auditService.record(user.getId(), "email.verified", "USER", user.getId(),
                null, ipHash);

        mailSender.sendSecurityNotice(previousEmail, "ShyID 邮箱已变更",
                "你的 ShyID 账号 @" + user.getUsername() + " 已更换邮箱。"
                        + "如果不是你本人操作，请立即联系管理员。");
        mailSender.sendSecurityNotice(email, "ShyID 邮箱验证成功",
                "你的 ShyID 账号 @" + user.getUsername() + " 已成功绑定并验证此邮箱。");
        return new EmailVerificationResponse(email, true);
    }

    @Transactional
    public void requestPasswordReset(String rawEmail, String ipHash) {
        String email = normalizeEmail(rawEmail);
        if (!rateLimitService.tryAcquire("password-forgot:ip", ipHash, 10,
                Duration.ofMinutes(15))) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "rate_limited",
                    "请求太频繁，请稍后再试。");
        }
        boolean allowedByEmail = rateLimitService.tryAcquire(
                "password-forgot:email", email, 3, Duration.ofHours(1));
        ensureMailConfigured();
        if (!allowedByEmail) {
            return;
        }
        User user = userMapper.findByEmail(email);
        if (user == null || !UserStatus.ACTIVE.name().equals(user.getStatus())
                || !user.isEmailVerified()) {
            return;
        }
        Instant now = Instant.now();
        tokenMapper.expirePending(user.getId(), RESET_PASSWORD, now);
        String rawToken = issueToken(user.getId(), RESET_PASSWORD, email, ipHash,
                PASSWORD_TOKEN_TTL, now);
        String link = properties.webBaseUrl() + "/reset-password#token=" + rawToken;
        mailSender.sendRequired(email, "重置你的 ShyID 密码",
                """
                你正在重置 ShyID 账号 @%s 的密码。

                请在 15 分钟内打开以下链接：
                %s

                如果不是你本人操作，请忽略这封邮件，原密码不会改变。"""
                        .formatted(user.getUsername(), link));
        auditService.record(user.getId(), "password.reset_requested", "USER",
                user.getId(), null, ipHash);
    }

    @Transactional
    public void resetPassword(String rawToken, String newPassword, String ipHash) {
        validatePassword(newPassword);
        if (!rateLimitService.tryAcquire("password-reset:ip", ipHash, 20,
                Duration.ofMinutes(15))) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "rate_limited",
                    "操作太频繁，请稍后再试。");
        }
        AccountActionToken token = requireToken(rawToken, RESET_PASSWORD);
        User user = requireActiveUser(token.getUserId());
        consumeToken(token);
        Instant now = Instant.now();
        user.setPasswordHash(passwordEncoder.encode(newPassword));
        user.setMustChangePassword(false);
        if (user.getEmail() != null && user.getEmail().equalsIgnoreCase(token.getTargetEmail())) {
            user.setEmailVerified(true);
            if (user.getEmailVerifiedAt() == null) {
                user.setEmailVerifiedAt(now);
            }
        }
        user.setUpdatedAt(now);
        userMapper.updateById(user);
        unifiedLogoutService.logoutAll(user.getId(), "password_reset");
        auditService.record(user.getId(), "user.password_reset", "USER", user.getId(),
                null, ipHash);
        mailSender.sendSecurityNotice(user.getEmail(), "ShyID 密码已重置",
                "你的 ShyID 账号 @" + user.getUsername()
                        + " 刚完成密码重置，所有已登录设备和应用授权均已退出。"
                        + "如果不是你本人操作，请立即联系管理员。");
    }

    @Transactional
    public MeResponse setPassword(String userId, String newPassword, String ipHash) {
        validatePassword(newPassword);
        User user = requireActiveUser(userId);
        if (user.getPasswordHash() != null && !user.getPasswordHash().isBlank()) {
            throw new ApiException(HttpStatus.CONFLICT, "password_already_set",
                    "账号已经设置密码，请使用修改密码。");
        }
        Instant now = Instant.now();
        user.setPasswordHash(passwordEncoder.encode(newPassword));
        user.setMustChangePassword(false);
        user.setUpdatedAt(now);
        userMapper.updateById(user);
        auditService.record(userId, "user.password_set", "USER", userId, null, ipHash);
        mailSender.sendSecurityNotice(user.getEmail(), "ShyID 登录密码已设置",
                "你的 ShyID 账号 @" + user.getUsername() + " 首次设置了登录密码。");
        return userService.toMe(user);
    }

    public void ensureMailConfigured() {
        if (!mailSender.isConfigured() && !properties.email().devLogEnabled()) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "email_not_configured",
                    "邮件服务尚未配置，请联系管理员。");
        }
    }

    @Scheduled(cron = "0 25 3 * * *")
    public void cleanupExpiredTokens() {
        tokenMapper.deleteOlderThan(Instant.now().minus(Duration.ofDays(7)));
    }

    private String issueToken(String userId, String purpose, String email, String ipHash,
                              Duration ttl, Instant now) {
        byte[] bytes = new byte[36];
        RANDOM.nextBytes(bytes);
        String rawToken = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        AccountActionToken token = new AccountActionToken();
        token.setUserId(userId);
        token.setPurpose(purpose);
        token.setTokenHash(HashUtil.sha256Hex(rawToken));
        token.setTargetEmail(email);
        token.setRequestIpHash(ipHash);
        token.setCreatedAt(now);
        token.setExpiresAt(now.plus(ttl));
        tokenMapper.insert(token);
        return rawToken;
    }

    private AccountActionToken requireToken(String rawToken, String... purposes) {
        if (rawToken == null || rawToken.isBlank()) {
            throw invalidToken();
        }
        AccountActionToken token = tokenMapper.findByHash(
                HashUtil.sha256Hex(rawToken.trim()));
        if (token == null || token.getConsumedAt() != null
                || !token.getExpiresAt().isAfter(Instant.now())
                || !List.of(purposes).contains(token.getPurpose())) {
            throw invalidToken();
        }
        return token;
    }

    private void consumeToken(AccountActionToken token) {
        if (tokenMapper.consume(token.getId(), Instant.now()) != 1) {
            throw invalidToken();
        }
    }

    private ApiException invalidToken() {
        return new ApiException(HttpStatus.BAD_REQUEST, "account_token_invalid",
                "链接已失效或已经使用，请重新获取。");
    }

    private User requireActiveUser(String userId) {
        User user = userMapper.selectById(userId);
        if (user == null || !UserStatus.ACTIVE.name().equals(user.getStatus())) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "account_unavailable",
                    "账号不存在或已停用。");
        }
        return user;
    }

    private String normalizeEmail(String value) {
        String email = value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
        if (email.isEmpty() || email.length() > 255
                || !email.matches("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "invalid_email",
                    "请输入有效的邮箱地址。");
        }
        return email;
    }

    private void validatePassword(String password) {
        if (password == null || password.length() < 10 || password.length() > 128) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "invalid_password",
                    "密码长度需为 10–128 个字符。");
        }
    }
}
