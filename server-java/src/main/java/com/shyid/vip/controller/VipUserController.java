package com.shyid.vip.controller;

import com.shyid.vip.dto.EntitlementsResponse;
import com.shyid.vip.dto.VipStatusResponse;
import com.shyid.vip.service.VipService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.User;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/me")
public class VipUserController {

    private final VipService vipService;

    public VipUserController(VipService vipService) {
        this.vipService = vipService;
    }

    @GetMapping("/vip")
    public VipStatusResponse myVip(@AuthenticationPrincipal User principal) {
        return vipService.statusFor(principal.getUsername());
    }

    @GetMapping("/entitlements")
    public EntitlementsResponse myEntitlements(@AuthenticationPrincipal User principal) {
        return vipService.entitlementsFor(principal.getUsername());
    }
}
