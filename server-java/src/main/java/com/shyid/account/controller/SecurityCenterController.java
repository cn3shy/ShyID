package com.shyid.account.controller;

import com.shyid.account.service.SecurityCenterService;
import com.shyid.account.dto.SecurityOverview;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/me/security")
public class SecurityCenterController {

    private final SecurityCenterService securityCenterService;

    public SecurityCenterController(SecurityCenterService securityCenterService) {
        this.securityCenterService = securityCenterService;
    }

    @GetMapping
    public SecurityOverview overview(
            @AuthenticationPrincipal org.springframework.security.core.userdetails.User principal,
            HttpServletRequest request) {
        return securityCenterService.overview(principal.getUsername(), request);
    }
}
