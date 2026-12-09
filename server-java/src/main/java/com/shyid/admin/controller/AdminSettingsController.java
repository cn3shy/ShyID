package com.shyid.admin.controller;

import com.shyid.admin.dto.SettingItem;
import com.shyid.admin.service.AdminSettingsService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/admin/settings")
public class AdminSettingsController {

    private final AdminSettingsService adminSettingsService;

    public AdminSettingsController(AdminSettingsService adminSettingsService) {
        this.adminSettingsService = adminSettingsService;
    }

    @GetMapping
    public List<SettingItem> list() {
        return adminSettingsService.list();
    }

    @PatchMapping
    public List<SettingItem> update(
            @AuthenticationPrincipal org.springframework.security.core.userdetails.User principal,
            @RequestBody List<SettingItem> items) {
        return adminSettingsService.update(items, principal.getUsername());
    }
}
