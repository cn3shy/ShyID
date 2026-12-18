package com.shyid.admin.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.shyid.admin.dto.SettingItem;
import com.shyid.admin.mapper.SettingMapper;
import com.shyid.admin.model.Setting;
import com.shyid.common.audit.AuditService;
import com.shyid.common.error.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

@Service
public class AdminSettingsService {

    private static final Set<String> ALLOWED_KEYS = Set.of(
            "registration.mode",
            "mfa.adminRequired",
            "passkey.loginEnabled"
    );
    private static final Set<String> REGISTRATION_MODES = Set.of(
            "OPEN",
            "INVITE_ONLY",
            "CLOSED"
    );

    private final SettingMapper settingMapper;
    private final AuditService auditService;
    private final ObjectMapper objectMapper;

    public AdminSettingsService(SettingMapper settingMapper, AuditService auditService,
                                ObjectMapper objectMapper) {
        this.settingMapper = settingMapper;
        this.auditService = auditService;
        this.objectMapper = objectMapper;
    }

    public List<SettingItem> list() {
        return settingMapper.selectList(new QueryWrapper<Setting>().orderByAsc("`key`"))
                .stream()
                .filter(setting -> ALLOWED_KEYS.contains(setting.key))
                .map(setting -> new SettingItem(setting.key, setting.value))
                .toList();
    }

    @Transactional
    public List<SettingItem> update(List<SettingItem> items, String actorId) {
        if (items == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "invalid_setting",
                    "设置内容不能为空");
        }
        Set<String> seenKeys = new HashSet<>();
        List<ValidatedSetting> validated = new ArrayList<>();
        for (SettingItem item : items) {
            if (item == null || item.key() == null || !ALLOWED_KEYS.contains(item.key())) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "invalid_setting",
                        "不支持的设置项");
            }
            if (!seenKeys.add(item.key())) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "invalid_setting",
                        "设置项不能重复");
            }
            validated.add(new ValidatedSetting(
                    item.key(), validateValue(item.key(), item.valueJson())));
        }
        for (ValidatedSetting item : validated) {
            Setting existing = settingMapper.selectById(item.key());
            if (existing == null) {
                Setting setting = new Setting();
                setting.key = item.key();
                setting.value = item.valueJson();
                setting.updatedBy = actorId;
                setting.updatedAt = Instant.now();
                settingMapper.insert(setting);
            } else {
                existing.value = item.valueJson();
                existing.updatedBy = actorId;
                existing.updatedAt = Instant.now();
                settingMapper.updateById(existing);
            }
        }
        auditService.record(actorId, "admin.settings_updated", "SETTINGS", null, null, null);
        return list();
    }

    private String validateValue(String key, String valueJson) {
        if (valueJson == null || valueJson.isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "invalid_setting",
                    "设置值不能为空");
        }
        String normalized = valueJson.trim();
        JsonNode node;
        try {
            node = objectMapper.readTree(normalized);
        } catch (Exception ex) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "invalid_setting",
                    "设置值必须是合法 JSON");
        }
        if ("registration.mode".equals(key)) {
            if (!node.isString() || !REGISTRATION_MODES.contains(node.stringValue())) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "invalid_setting",
                        "注册模式只能是 OPEN、INVITE_ONLY 或 CLOSED");
            }
        } else if ("mfa.adminRequired".equals(key) && !node.isBoolean()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "invalid_setting",
                    "管理员强制 TOTP 必须是布尔值");
        } else if ("passkey.loginEnabled".equals(key) && !node.isBoolean()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "invalid_setting",
                    "Passkey 登录开关必须是布尔值");
        }
        return normalized;
    }

    private record ValidatedSetting(String key, String valueJson) {
    }
}
