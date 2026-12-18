package com.shyid.auth.security;

import com.shyid.admin.mapper.SettingMapper;
import com.shyid.admin.model.Setting;
import com.shyid.user.model.User;
import com.shyid.user.model.UserRole;
import org.springframework.stereotype.Service;

@Service
public class AuthenticationPolicyService {

    private final SettingMapper settingMapper;

    public AuthenticationPolicyService(SettingMapper settingMapper) {
        this.settingMapper = settingMapper;
    }

    public boolean requiresAdminMfa(User user) {
        UserRole role;
        try {
            role = UserRole.from(user.getRole());
        } catch (IllegalArgumentException exception) {
            return false;
        }
        return role.isAdmin() && adminMfaRequired();
    }

    public boolean adminMfaRequired() {
        try {
            Setting setting = settingMapper.selectById("mfa.adminRequired");
            if (setting == null || setting.value == null) {
                return false;
            }
            return "true".equalsIgnoreCase(setting.value.trim());
        } catch (RuntimeException exception) {
            return true;
        }
    }

    public boolean passkeyLoginEnabled() {
        try {
            Setting setting = settingMapper.selectById("passkey.loginEnabled");
            if (setting == null || setting.value == null) {
                return true;
            }
            return !"false".equalsIgnoreCase(setting.value.trim());
        } catch (RuntimeException exception) {
            return true;
        }
    }
}
