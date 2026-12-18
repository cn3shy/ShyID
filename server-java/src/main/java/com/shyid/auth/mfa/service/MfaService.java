package com.shyid.auth.mfa.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.shyid.auth.mfa.dto.MfaSetupResponse;
import com.shyid.auth.mfa.mapper.MfaRecoveryCodeMapper;
import com.shyid.auth.mfa.mapper.UserMfaMapper;
import com.shyid.auth.mfa.model.MfaRecoveryCode;
import com.shyid.auth.mfa.model.UserMfa;
import com.shyid.common.audit.AuditService;
import com.shyid.common.config.ShyIdProperties;
import com.shyid.common.crypto.AesGcmUtil;
import com.shyid.common.crypto.HashUtil;
import com.shyid.common.crypto.TotpUtil;
import com.shyid.common.error.ApiException;
import com.shyid.user.model.User;
import com.shyid.user.service.UserService;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * TOTP enrollment and verification. Secrets are AES-256-GCM encrypted at rest;
 * recovery codes are stored as SHA-256 hashes and are single-use.
 */
@Service
public class MfaService {

    private static final int RECOVERY_CODE_COUNT = 8;

    private final UserMfaMapper userMfaMapper;
    private final MfaRecoveryCodeMapper recoveryCodeMapper;
    private final AesGcmUtil aesGcm;
    private final UserService userService;
    private final PasswordEncoder passwordEncoder;
    private final AuditService auditService;
    private final ShyIdProperties properties;

    public MfaService(UserMfaMapper userMfaMapper,
                      MfaRecoveryCodeMapper recoveryCodeMapper,
                      AesGcmUtil aesGcm,
                      UserService userService,
                      PasswordEncoder passwordEncoder,
                      AuditService auditService,
                      ShyIdProperties properties) {
        this.userMfaMapper = userMfaMapper;
        this.recoveryCodeMapper = recoveryCodeMapper;
        this.aesGcm = aesGcm;
        this.userService = userService;
        this.passwordEncoder = passwordEncoder;
        this.auditService = auditService;
        this.properties = properties;
    }

    public boolean isEnabled(String userId) {
        UserMfa enrollment = userMfaMapper.selectById(userId);
        return enrollment != null && enrollment.isEnabled();
    }

    public MfaSetupResponse setup(String userId) {
        if (isEnabled(userId)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "mfa_already_enabled",
                    "两步验证已启用；如需重置请先关闭。");
        }
        String secret = TotpUtil.generateSecret();
        User user = userService.requireById(userId);
        Instant now = Instant.now();
        UserMfa enrollment = new UserMfa();
        UserMfa existing = userMfaMapper.selectById(userId);
        if (existing == null) {
            enrollment.setUserId(userId);
            enrollment.setSecretCipher(aesGcm.encrypt(secret));
            enrollment.setEnabled(false);
            enrollment.setCreatedAt(now);
            enrollment.setUpdatedAt(now);
            userMfaMapper.insert(enrollment);
        } else {
            existing.setSecretCipher(aesGcm.encrypt(secret));
            existing.setEnabled(false);
            existing.setUpdatedAt(now);
            userMfaMapper.updateById(existing);
        }
        auditService.record(userId, "mfa.setup", "USER", userId, null, null);
        String issuer = properties.issuer().replaceFirst("^https?://", "");
        return new MfaSetupResponse(secret,
                TotpUtil.otpauthUri(issuer, user.getUsername(), secret));
    }

    @Transactional
    public List<String> enable(String userId, String code) {
        UserMfa enrollment = userMfaMapper.selectById(userId);
        if (enrollment == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "mfa_not_setup", "请先生成两步验证密钥。");
        }
        if (enrollment.isEnabled()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "mfa_already_enabled", "两步验证已启用。");
        }
        if (!verifyTotp(enrollment, code)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "mfa_invalid_code", "验证码不正确。");
        }
        enrollment.setEnabled(true);
        enrollment.setEnabledAt(Instant.now());
        enrollment.setUpdatedAt(Instant.now());
        userMfaMapper.updateById(enrollment);
        List<String> codes = replaceRecoveryCodes(userId);
        auditService.record(userId, "mfa.enabled", "USER", userId, null, null);
        return codes;
    }

    @Transactional
    public void disable(String userId, String password, String code, String ipHash) {
        User user = userService.requireById(userId);
        if (user.getPasswordHash() == null
                || !passwordEncoder.matches(password, user.getPasswordHash())) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "invalid_credentials", "密码不正确。");
        }
        UserMfa enrollment = userMfaMapper.selectById(userId);
        if (enrollment == null || !enrollment.isEnabled()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "mfa_not_enabled", "两步验证尚未启用。");
        }
        if (!verifyLoginCode(userId, enrollment, code)) {
            auditService.record(userId, "mfa.failed", "USER", userId, null, ipHash);
            throw new ApiException(HttpStatus.BAD_REQUEST, "mfa_invalid_code", "验证码不正确。");
        }
        userMfaMapper.deleteById(userId);
        recoveryCodeMapper.delete(new QueryWrapper<MfaRecoveryCode>().eq("user_id", userId));
        auditService.record(userId, "mfa.disabled", "USER", userId, null, ipHash);
    }

    @Transactional
    public List<String> regenerateRecoveryCodes(String userId, String code) {
        UserMfa enrollment = requireEnabled(userId);
        if (!verifyTotp(enrollment, code)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "mfa_invalid_code", "验证码不正确。");
        }
        List<String> codes = replaceRecoveryCodes(userId);
        auditService.record(userId, "mfa.recovery_regenerated", "USER", userId, null, null);
        return codes;
    }

    /** Login-time verification: accepts a TOTP code or a recovery code. */
    public boolean verifyLoginCode(String userId, String rawCode) {
        return verifyLoginCodeDetailed(userId, rawCode).valid();
    }

    public MfaVerification verifyLoginCodeDetailed(String userId, String rawCode) {
        UserMfa enrollment = userMfaMapper.selectById(userId);
        if (enrollment == null || !enrollment.isEnabled()) {
            return MfaVerification.failed();
        }
        String normalized = rawCode == null ? "" : rawCode.trim();
        if (normalized.matches("\\d{6}")) {
            boolean ok = verifyTotp(enrollment, normalized);
            if (!ok) {
                auditService.record(userId, "mfa.failed", "USER", userId, null, null);
            }
            return new MfaVerification(ok, ok ? "otp" : null);
        }
        boolean recovery = consumeRecoveryCode(userId, normalized);
        return new MfaVerification(recovery, recovery ? "recovery" : null);
    }

    private boolean verifyLoginCode(String userId, UserMfa enrollment, String rawCode) {
        String normalized = rawCode == null ? "" : rawCode.trim();
        if (normalized.matches("\\d{6}")) {
            boolean ok = verifyTotp(enrollment, normalized);
            if (!ok) {
                auditService.record(userId, "mfa.failed", "USER", userId, null, null);
            }
            return ok;
        }
        return consumeRecoveryCode(userId, normalized);
    }

    private boolean verifyTotp(UserMfa enrollment, String code) {
        String secret = aesGcm.decrypt(enrollment.getSecretCipher());
        String digits = code == null ? "" : code.replaceAll("\\s", "");
        if (!digits.matches("\\d{6}")) {
            return false;
        }
        return TotpUtil.verify(secret, Integer.parseInt(digits));
    }

    private boolean consumeRecoveryCode(String userId, String rawCode) {
        String normalized = rawCode == null ? ""
                : rawCode.trim().toLowerCase(Locale.ROOT).replace(" ", "");
        if (normalized.isBlank()) {
            return false;
        }
        String hash = HashUtil.sha256Hex(normalized);
        return recoveryCodeMapper.markUsed(userId, hash) > 0;
    }

    private List<String> replaceRecoveryCodes(String userId) {
        recoveryCodeMapper.delete(new QueryWrapper<MfaRecoveryCode>().eq("user_id", userId));
        List<String> plainCodes = new ArrayList<>();
        Instant now = Instant.now();
        for (int i = 0; i < RECOVERY_CODE_COUNT; i++) {
            String code = TotpUtil.generateRecoveryCode();
            MfaRecoveryCode entity = new MfaRecoveryCode();
            entity.setUserId(userId);
            entity.setCodeHash(HashUtil.sha256Hex(code));
            entity.setCreatedAt(now);
            recoveryCodeMapper.insert(entity);
            plainCodes.add(code);
        }
        return plainCodes;
    }

    private UserMfa requireEnabled(String userId) {
        UserMfa enrollment = userMfaMapper.selectById(userId);
        if (enrollment == null || !enrollment.isEnabled()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "mfa_not_enabled", "两步验证尚未启用。");
        }
        return enrollment;
    }

    public record MfaVerification(boolean valid, String method) {
        public static MfaVerification failed() {
            return new MfaVerification(false, null);
        }
    }
}
