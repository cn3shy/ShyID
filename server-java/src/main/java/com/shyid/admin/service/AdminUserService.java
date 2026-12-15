package com.shyid.admin.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.shyid.admin.dto.ResetPasswordResponse;
import com.shyid.admin.dto.UpdateUserRequest;
import com.shyid.admin.dto.UserSummary;
import com.shyid.auth.service.SessionService;
import com.shyid.auth.service.UserAuthorizationCleanup;
import com.shyid.common.audit.AuditService;
import com.shyid.common.error.ApiException;
import com.shyid.common.web.PageResponse;
import com.shyid.user.mapper.UserMapper;
import com.shyid.user.model.User;
import com.shyid.user.model.UserRole;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;

@Service
public class AdminUserService {

    private static final SecureRandom RANDOM = new SecureRandom();

    private final UserMapper userMapper;
    private final SessionService sessionService;
    private final UserAuthorizationCleanup authorizationCleanup;
    private final AuditService auditService;
    private final PasswordEncoder passwordEncoder;

    public AdminUserService(UserMapper userMapper, SessionService sessionService,
                            UserAuthorizationCleanup authorizationCleanup,
                            AuditService auditService, PasswordEncoder passwordEncoder) {
        this.userMapper = userMapper;
        this.sessionService = sessionService;
        this.authorizationCleanup = authorizationCleanup;
        this.auditService = auditService;
        this.passwordEncoder = passwordEncoder;
    }

    public PageResponse<UserSummary> list(String query, int page, int pageSize) {
        int normalizedPage = Math.max(1, page);
        int normalizedSize = Math.max(1, Math.min(pageSize, 100));
        QueryWrapper<User> wrapper = new QueryWrapper<>();
        if (query != null && !query.isBlank()) {
            String value = query.trim();
            wrapper.and(w -> w.like("username", value)
                    .or().like("display_name", value)
                    .or().like("email", value));
        }
        wrapper.orderByDesc("created_at");
        Page<User> result = userMapper.selectPage(new Page<>(normalizedPage, normalizedSize), wrapper);
        return new PageResponse<>(result.getRecords().stream().map(this::toSummary).toList(),
                result.getTotal(), normalizedPage, normalizedSize);
    }

    public UserSummary get(String id) {
        return toSummary(require(id));
    }

    @Transactional
    public UserSummary update(String id, UpdateUserRequest request, String actorId,
                              boolean actorIsOwner) {
        User target = require(id);
        String newRole = request.role();
        String newStatus = request.status();

        if (request.displayName() != null) {
            String displayName = request.displayName().trim();
            if (displayName.isEmpty()) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "invalid_display_name",
                        "显示名不能为空");
            }
            target.setDisplayName(displayName);
        }
        if (request.email() != null) {
            String email = request.email().trim();
            if (!email.equals(target.getEmail())) {
                target.setEmail(email.isEmpty() ? null : email);
                target.setEmailVerified(false);
            }
        }
        if (request.bio() != null) {
            String bio = request.bio().trim();
            target.setBio(bio.isEmpty() ? null : bio);
        }

        if (UserRole.OWNER.name().equals(target.getRole())) {
            if (newRole != null && !UserRole.OWNER.name().equals(newRole)) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "owner_protected",
                        "OWNER 不能被降级");
            }
            if (newStatus != null && !"ACTIVE".equals(newStatus)) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "owner_protected",
                        "OWNER 不能被禁用");
            }
        }
        if (UserRole.OWNER.name().equals(newRole) && !actorIsOwner) {
            throw new ApiException(HttpStatus.FORBIDDEN, "forbidden", "只有 OWNER 可以授予 OWNER");
        }
        if ((UserRole.ADMIN.name().equals(newRole) || UserRole.ADMIN.name().equals(target.getRole()))
                && !actorIsOwner) {
            throw new ApiException(HttpStatus.FORBIDDEN, "forbidden",
                    "只有 OWNER 可以授予或调整 ADMIN");
        }

        if (newRole != null) {
            target.setRole(newRole);
        }
        if (newStatus != null) {
            target.setStatus(newStatus);
        }
        target.setUpdatedAt(Instant.now());
        userMapper.updateById(target);

        if ("DISABLED".equals(newStatus)) {
            sessionService.revokeAll(target.getId());
            authorizationCleanup.revokeAll(target.getId());
        }
        auditService.record(actorId, "admin.user_updated", "USER", target.getId(), null, null);
        return toSummary(target);
    }

    @Transactional
    public ResetPasswordResponse resetPassword(String id, String actorId, boolean actorIsOwner) {
        User target = require(id);
        if (UserRole.OWNER.name().equals(target.getRole()) && !actorIsOwner) {
            throw new ApiException(HttpStatus.FORBIDDEN, "forbidden", "只有 OWNER 可以重置 OWNER 的密码");
        }
        if (UserRole.ADMIN.name().equals(target.getRole()) && !actorIsOwner) {
            throw new ApiException(HttpStatus.FORBIDDEN, "forbidden", "只有 OWNER 可以重置 ADMIN 的密码");
        }
        byte[] bytes = new byte[18];
        RANDOM.nextBytes(bytes);
        String temporaryPassword = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        target.setPasswordHash(passwordEncoder.encode(temporaryPassword));
        target.setMustChangePassword(true);
        target.setUpdatedAt(Instant.now());
        userMapper.updateById(target);

        sessionService.revokeAll(target.getId());
        authorizationCleanup.revokeAll(target.getId());
        auditService.record(actorId, "admin.password_reset", "USER", target.getId(), null, null);
        return new ResetPasswordResponse(temporaryPassword);
    }

    private User require(String id) {
        User user = userMapper.selectById(id);
        if (user == null) {
            throw new ApiException(HttpStatus.NOT_FOUND, "user_not_found", "没有找到这个 Shy友");
        }
        return user;
    }

    private UserSummary toSummary(User user) {
        return new UserSummary(user.getId(), user.getUsername(), user.getDisplayName(),
                user.getEmail(), user.getBio(), user.getAvatarUrl(), user.getRole(),
                user.getStatus(), user.getLastLoginAt(), user.getCreatedAt());
    }
}
