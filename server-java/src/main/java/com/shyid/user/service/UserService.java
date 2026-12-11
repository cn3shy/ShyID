package com.shyid.user.service;

import com.shyid.auth.dto.ChangePasswordRequest;
import com.shyid.auth.dto.MeResponse;
import com.shyid.auth.dto.RegisterRequest;
import com.shyid.auth.dto.UpdateProfileRequest;
import com.shyid.common.audit.AuditService;
import com.shyid.common.error.ApiException;
import com.shyid.user.dto.RegisterResponse;
import com.shyid.user.mapper.UserMapper;
import com.shyid.user.model.User;
import com.shyid.user.model.UserRole;
import com.shyid.user.model.UserStatus;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

@Service
public class UserService {

    private static final Set<String> RESERVED_USERNAMES = Set.of(
            "admin", "root", "shyid", "system", "owner", "support", "security"
    );

    private final UserMapper userMapper;
    private final InviteService inviteService;
    private final PasswordEncoder passwordEncoder;
    private final AuditService auditService;
    private final com.shyid.points.service.PointsService pointsService;
    private final com.shyid.vip.mapper.OutboxMapper outboxMapper;

    public UserService(UserMapper userMapper, InviteService inviteService,
                       PasswordEncoder passwordEncoder, AuditService auditService,
                       com.shyid.points.service.PointsService pointsService,
                       com.shyid.vip.mapper.OutboxMapper outboxMapper) {
        this.userMapper = userMapper;
        this.inviteService = inviteService;
        this.passwordEncoder = passwordEncoder;
        this.auditService = auditService;
        this.pointsService = pointsService;
        this.outboxMapper = outboxMapper;
    }

    public User findByUsername(String username) {
        if (username == null || username.isBlank()) {
            return null;
        }
        return userMapper.findByUsername(username.trim());
    }

    public User findById(String id) {
        return userMapper.selectById(id);
    }

    /** Used by inbound identity auto-registration (THIRD_PARTY_AUTO). */
    public void insertExternal(User user) {
        userMapper.insert(user);
    }

    public User requireById(String id) {
        User user = findById(id);
        if (user == null) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "unauthorized", "请先登录 ShyID");
        }
        return user;
    }

    @Transactional
    public RegisterResponse register(RegisterRequest request, String ipHash) {
        String username = request.username().trim();
        validateUsername(username);

        if (userMapper.findByUsername(username) != null) {
            throw new ApiException(HttpStatus.CONFLICT, "username_taken", "该用户名已被使用");
        }

        inviteService.consume(request.inviteCode());

        Instant now = Instant.now();
        String displayName = request.displayName() == null || request.displayName().isBlank()
                ? username : request.displayName().trim();

        User user = new User();
        user.setId(UUID.randomUUID().toString());
        user.setUsername(username);
        user.setDisplayName(displayName);
        user.setPasswordHash(passwordEncoder.encode(request.password()));
        user.setMustChangePassword(false);
        user.setEmailVerified(false);
        user.setRole(UserRole.USER.name());
        user.setStatus(UserStatus.ACTIVE.name());
        user.setCreatedAt(now);
        user.setUpdatedAt(now);
        userMapper.insert(user);

        auditService.record(user.getId(), "user.registered", "USER", user.getId(),
                new RegisteredDetail(username), ipHash);
        pointsService.signupReward(user.getId());
        outboxMapper.insert(com.shyid.vip.model.OutboxEvent.pending("USER", user.getId(),
                "user.created",
                new tools.jackson.databind.json.JsonMapper().createObjectNode()
                        .put("userId", user.getId())
                        .put("username", username)
                        .toString(),
                Instant.now()));

        return new RegisterResponse(user.getId(), user.getUsername(), user.getDisplayName());
    }

    @Transactional
    public MeResponse updateProfile(String userId, UpdateProfileRequest request,
                                    String ipHash) {
        User user = requireById(userId);
        if (request.displayName() != null) {
            String displayName = request.displayName().trim();
            if (displayName.isEmpty()) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "invalid_display_name",
                        "显示名不能为空");
            }
            user.setDisplayName(displayName);
        }
        if (request.avatarUrl() != null) {
            String avatarUrl = request.avatarUrl().trim();
            if (!avatarUrl.isEmpty() && !avatarUrl.startsWith("https://")) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "invalid_avatar_url",
                        "头像地址必须是 HTTPS 链接");
            }
            user.setAvatarUrl(avatarUrl.isEmpty() ? null : avatarUrl);
        }
        if (request.bio() != null) {
            String bio = request.bio().trim();
            user.setBio(bio.isEmpty() ? null : bio);
        }
        user.setUpdatedAt(Instant.now());
        userMapper.updateById(user);
        auditService.record(userId, "user.profile_updated", "USER", userId, null, ipHash);
        return toMe(user);
    }

    @Transactional
    public void changePassword(String userId, ChangePasswordRequest request, String ipHash) {
        User user = requireById(userId);
        if (user.getPasswordHash() == null
                || !passwordEncoder.matches(request.currentPassword(), user.getPasswordHash())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "current_password_invalid",
                    "当前密码不正确");
        }
        user.setPasswordHash(passwordEncoder.encode(request.newPassword()));
        user.setMustChangePassword(false);
        user.setUpdatedAt(Instant.now());
        userMapper.updateById(user);
        auditService.record(userId, "user.password_changed", "USER", userId, null, ipHash);
    }

    public void updateLastLogin(String userId) {
        User user = userMapper.selectById(userId);
        if (user == null) {
            return;
        }
        user.setLastLoginAt(Instant.now());
        user.setUpdatedAt(Instant.now());
        userMapper.updateById(user);
    }

    public org.springframework.security.core.userdetails.User toSecurityUser(User user) {
        return (org.springframework.security.core.userdetails.User)
                org.springframework.security.core.userdetails.User.withUsername(user.getId())
                        .password(user.getPasswordHash() == null ? "" : user.getPasswordHash())
                        .authorities("ROLE_" + user.getRole())
                        .build();
    }

    public MeResponse toMe(User user) {
        return new MeResponse(user.getId(), user.getUsername(), user.getDisplayName(),
                user.getAvatarUrl(), user.getBio(), user.getRole(), user.isMustChangePassword());
    }

    private void validateUsername(String username) {
        if (username.length() < 3 || username.length() > 24
                || !username.matches("^[A-Za-z0-9_-]+$")) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "invalid_username",
                    "用户名需为 3–24 个字母、数字、_ 或 -");
        }
        if (RESERVED_USERNAMES.contains(username.toLowerCase(Locale.ROOT))) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "reserved_username",
                    "这个用户名不能使用");
        }
    }

    private record RegisteredDetail(String username) {
    }
}
