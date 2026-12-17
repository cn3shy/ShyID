package com.shyid.admin;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.shyid.admin.dto.SettingItem;
import com.shyid.admin.mapper.SettingMapper;
import com.shyid.admin.model.Setting;
import com.shyid.admin.service.AdminSettingsService;
import com.shyid.common.audit.AuditService;
import com.shyid.common.error.ApiException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import tools.jackson.databind.ObjectMapper;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AdminSettingsServiceTest {

    private SettingMapper settingMapper;
    private AuditService auditService;
    private AdminSettingsService service;

    @BeforeEach
    void setUp() {
        settingMapper = mock(SettingMapper.class);
        auditService = mock(AuditService.class);
        service = new AdminSettingsService(settingMapper, auditService, new ObjectMapper());
    }

    @Test
    void savesTypedRegistrationModeAndAdminMfaBoolean() {
        Setting registration = setting("registration.mode", "\"INVITE_ONLY\"");
        Setting mfa = setting("mfa.adminRequired", "false");
        when(settingMapper.selectById("registration.mode")).thenReturn(registration);
        when(settingMapper.selectById("mfa.adminRequired")).thenReturn(mfa);
        when(settingMapper.selectList(any(QueryWrapper.class)))
                .thenReturn(List.of(registration, mfa));

        List<SettingItem> result = service.update(List.of(
                new SettingItem("registration.mode", " \"OPEN\" "),
                new SettingItem("mfa.adminRequired", "true")
        ), "admin-id");

        assertThat(registration.value).isEqualTo("\"OPEN\"");
        assertThat(mfa.value).isEqualTo("true");
        assertThat(result).extracting(SettingItem::valueJson)
                .containsExactly("\"OPEN\"", "true");
        verify(settingMapper).updateById(registration);
        verify(settingMapper).updateById(mfa);
        verify(auditService).record("admin-id", "admin.settings_updated", "SETTINGS",
                null, null, null);
    }

    @Test
    void rejectsUnsupportedRegistrationMode() {
        assertInvalid(new SettingItem("registration.mode", "\"BOGUS\""));
    }

    @Test
    void rejectsNonStringRegistrationMode() {
        assertInvalid(new SettingItem("registration.mode", "123"));
    }

    @Test
    void rejectsNonBooleanAdminMfaValue() {
        assertInvalid(new SettingItem("mfa.adminRequired", "\"true\""));
    }

    @Test
    void rejectsDuplicateKeysBeforeWriting() {
        assertThatThrownBy(() -> service.update(List.of(
                new SettingItem("registration.mode", "\"OPEN\""),
                new SettingItem("registration.mode", "\"CLOSED\"")
        ), "admin-id"))
                .isInstanceOfSatisfying(ApiException.class, exception -> {
                    assertThat(exception.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(exception.getCode()).isEqualTo("invalid_setting");
                });

        verify(settingMapper, never()).insert(any(Setting.class));
        verify(settingMapper, never()).updateById(any(Setting.class));
        verify(auditService, never()).record(anyString(), anyString(), anyString(),
                any(), any(), any());
    }

    @Test
    void listsStoredValuesWithoutRevalidatingLegacyData() {
        Setting legacy = setting("registration.mode", "\"CLOSED\"");
        when(settingMapper.selectList(any(QueryWrapper.class))).thenReturn(List.of(legacy));

        assertThat(service.list()).containsExactly(new SettingItem("registration.mode", "\"CLOSED\""));
    }

    private void assertInvalid(SettingItem item) {
        assertThatThrownBy(() -> service.update(List.of(item), "admin-id"))
                .isInstanceOfSatisfying(ApiException.class, exception -> {
                    assertThat(exception.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(exception.getCode()).isEqualTo("invalid_setting");
                });
        verify(settingMapper, never()).selectById(anyString());
        verify(settingMapper, never()).insert(any(Setting.class));
        verify(settingMapper, never()).updateById(any(Setting.class));
    }

    private Setting setting(String key, String value) {
        Setting setting = new Setting();
        setting.key = key;
        setting.value = value;
        return setting;
    }
}
