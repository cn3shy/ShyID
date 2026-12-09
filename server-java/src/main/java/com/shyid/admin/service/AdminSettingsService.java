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
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.util.List;
import java.util.Set;

@Service
public class AdminSettingsService {

    private static final Set<String> ALLOWED_KEYS = Set.of(
            "registration.mode",
            "points.signupReward",
            "points.checkinReward",
            "points.defaultSpendLimit",
            "mfa.adminRequired",
            "badge.enabled"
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
                .map(setting -> new SettingItem(setting.key, setting.value))
                .toList();
    }

    @Transactional
    public List<SettingItem> update(List<SettingItem> items, String actorId) {
        for (SettingItem item : items) {
            if (item.key() == null || !ALLOWED_KEYS.contains(item.key())) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "invalid_setting",
                        "不支持的设置项");
            }
            validateJson(item.valueJson());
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

    private void validateJson(String valueJson) {
        if (valueJson == null || valueJson.isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "invalid_setting",
                    "设置值不能为空");
        }
        try {
            objectMapper.readTree(valueJson);
        } catch (Exception ex) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "invalid_setting",
                    "设置值必须是合法 JSON");
        }
    }
}
