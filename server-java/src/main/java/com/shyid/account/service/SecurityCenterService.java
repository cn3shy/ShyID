package com.shyid.account.service;

import com.shyid.account.dto.SecurityOverview;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.shyid.admin.mapper.SettingMapper;
import com.shyid.admin.model.Setting;
import com.shyid.auth.mfa.service.MfaService;
import com.shyid.auth.security.AuthenticationPolicyService;
import com.shyid.auth.passkey.service.PasskeyService;
import com.shyid.common.crypto.HashUtil;
import com.shyid.identity.mapper.UserIdentityMapper;
import com.shyid.identity.model.UserIdentity;
import com.shyid.user.model.User;
import com.shyid.user.service.UserService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Service;

import java.util.List;
@Service
public class SecurityCenterService {

    private final UserService userService;
    private final MfaService mfaService;
    private final PasskeyService passkeyService;
    private final UserIdentityMapper identityMapper;
    private final SettingMapper settingMapper;
    private final AuthenticationPolicyService policyService;

    public SecurityCenterService(UserService userService, MfaService mfaService,
                                 PasskeyService passkeyService,
                                 UserIdentityMapper identityMapper,
                                 SettingMapper settingMapper,
                                 AuthenticationPolicyService policyService) {
        this.userService = userService;
        this.mfaService = mfaService;
        this.passkeyService = passkeyService;
        this.identityMapper = identityMapper;
        this.settingMapper = settingMapper;
        this.policyService = policyService;
    }

    public SecurityOverview overview(String userId, HttpServletRequest request) {
        User user = userService.requireById(userId);
        return new SecurityOverview(
                user.getEmail(),
                user.isEmailVerified(),
                user.getPasswordHash() != null && !user.getPasswordHash().isBlank(),
                mfaService.isEnabled(userId),
                adminMfaRequired(),
                policyService.passkeyLoginEnabled(),
                passkeyService.list(userId).size(),
                identityMapper.selectList(new QueryWrapper<UserIdentity>()
                        .eq("user_id", userId)).stream().map(UserIdentity::getProvider).toList(),
                HashUtil.sha256Hex(request.getRemoteAddr() == null
                        ? "unknown" : request.getRemoteAddr()));
    }

    private boolean adminMfaRequired() {
        try {
            Setting setting = settingMapper.selectById("mfa.adminRequired");
            return setting != null && setting.value != null
                    && "true".equalsIgnoreCase(setting.value.trim());
        } catch (RuntimeException exception) {
            return false;
        }
    }
}
