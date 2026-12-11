package com.shyid.vip.controller;

import com.shyid.integration.service.InternalGuardService;
import com.shyid.vip.dto.InternalVipResponse;
import com.shyid.vip.service.VipService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Internal VIP lookup (design 9.5): scope internal.vip.read, consent-gated,
 * entitlements come from server-side plans only (never from client input).
 */
@RestController
@RequestMapping("/internal/v1")
public class InternalVipController {

    private final VipService vipService;
    private final InternalGuardService guard;

    public InternalVipController(VipService vipService, InternalGuardService guard) {
        this.vipService = vipService;
        this.guard = guard;
    }

    @GetMapping("/vip/{userId}")
    public InternalVipResponse vip(@AuthenticationPrincipal Jwt jwt,
                                   @PathVariable String userId) {
        guard.requireClientId(jwt, "GET /internal/v1/vip/{userId}");
        String appId = guard.requireAppId(jwt);
        guard.requireUserAuthorized(jwt, appId, userId);
        return vipService.internalVip(userId);
    }
}
