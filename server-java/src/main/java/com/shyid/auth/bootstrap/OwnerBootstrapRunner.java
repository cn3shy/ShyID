package com.shyid.auth.bootstrap;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.shyid.common.audit.AuditService;
import com.shyid.common.config.ShyIdProperties;
import com.shyid.user.mapper.UserMapper;
import com.shyid.user.model.User;
import com.shyid.user.model.UserRole;
import com.shyid.user.model.UserStatus;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.UUID;

@Component
public class OwnerBootstrapRunner implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(OwnerBootstrapRunner.class);

    private final UserMapper userMapper;
    private final PasswordEncoder passwordEncoder;
    private final ShyIdProperties properties;
    private final AuditService auditService;

    public OwnerBootstrapRunner(UserMapper userMapper, PasswordEncoder passwordEncoder,
                                ShyIdProperties properties, AuditService auditService) {
        this.userMapper = userMapper;
        this.passwordEncoder = passwordEncoder;
        this.properties = properties;
        this.auditService = auditService;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        Long ownerCount = userMapper.selectCount(
                new LambdaQueryWrapper<User>().eq(User::getRole, UserRole.OWNER.name()));
        if (ownerCount != null && ownerCount > 0) {
            return;
        }

        ShyIdProperties.Owner owner = properties.owner();
        String username = owner == null || owner.username() == null || owner.username().isBlank()
                ? "owner" : owner.username().trim();
        String configuredPassword = owner == null ? null : owner.password();
        boolean generated = configuredPassword == null || configuredPassword.isBlank();
        String password = generated ? randomPassword() : configuredPassword;
        if (password.length() < 10 || password.length() > 128) {
            throw new IllegalStateException("SHYID_OWNER_PASSWORD must be 10–128 characters");
        }

        Instant now = Instant.now();
        User user = new User();
        user.setId(UUID.randomUUID().toString());
        user.setUsername(username);
        user.setDisplayName(username);
        user.setPasswordHash(passwordEncoder.encode(password));
        user.setMustChangePassword(generated);
        user.setEmailVerified(false);
        user.setRole(UserRole.OWNER.name());
        user.setStatus(UserStatus.ACTIVE.name());
        user.setCreatedAt(now);
        user.setUpdatedAt(now);
        userMapper.insert(user);

        auditService.record(null, "owner.initialized", "USER", user.getId(), null, null);
        if (generated) {
            // The only permitted password log: generated once, must be changed on first login.
            log.warn("ShyID owner initialized. username={} temporaryPassword={} "
                    + "(change it on first login)", username, password);
        } else {
            log.info("ShyID owner initialized: {}", username);
        }
    }

    private String randomPassword() {
        byte[] bytes = new byte[18];
        new SecureRandom().nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
