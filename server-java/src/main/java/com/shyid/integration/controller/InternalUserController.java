package com.shyid.integration.controller;

import com.shyid.integration.dto.InternalUserResponse;
import com.shyid.integration.service.InternalGuardService;
import com.shyid.integration.service.InternalUserService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Internal API: user lookups. server-to-server only (client credentials);
 * consent-gated, minimal fields, no email.
 */
@RestController
@RequestMapping("/internal/v1")
public class InternalUserController {

    private final InternalUserService userService;
    private final InternalGuardService guard;

    public InternalUserController(InternalUserService userService, InternalGuardService guard) {
        this.userService = userService;
        this.guard = guard;
    }

    @GetMapping("/users/{userId}")
    public InternalUserResponse user(@AuthenticationPrincipal Jwt jwt,
                                     @PathVariable String userId) {
        guard.requireClientId(jwt, "GET /internal/v1/users/{id}");
        return userService.getUser(jwt, userId);
    }

    @GetMapping("/apps/{appId}/members/{userId}")
    public com.shyid.integration.dto.InternalMemberResponse member(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable String appId,
            @PathVariable String userId) {
        guard.requireClientId(jwt, "GET /internal/v1/apps/{appId}/members/{userId}");
        return userService.getMember(jwt, appId, userId);
    }
}
