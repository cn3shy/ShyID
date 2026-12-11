package com.shyid.points.controller;

import com.shyid.integration.service.InternalGuardService;
import com.shyid.points.dto.InternalPointsChangeRequest;
import com.shyid.points.dto.InternalPointsChangeResponse;
import com.shyid.points.dto.InternalPointsRefundRequest;
import com.shyid.points.dto.PointsBalanceResponse;
import com.shyid.points.service.PointsService;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Internal points API (design 6.3). award needs no user consent; spend,
 * refund and balance reads require an active user consent for the calling
 * app (or the audited FIRST_PARTY opt-out).
 */
@RestController
@RequestMapping("/internal/v1/points")
public class InternalPointsController {

    private final PointsService pointsService;
    private final InternalGuardService guard;

    public InternalPointsController(PointsService pointsService, InternalGuardService guard) {
        this.pointsService = pointsService;
        this.guard = guard;
    }

    @PostMapping("/award")
    public InternalPointsChangeResponse award(@AuthenticationPrincipal Jwt jwt,
                                              @Valid @RequestBody InternalPointsChangeRequest request) {
        guard.requireClientId(jwt, "POST /internal/v1/points/award");
        String appId = guard.requireAppId(jwt);
        return pointsService.award(appId, request);
    }

    @PostMapping("/spend")
    public InternalPointsChangeResponse spend(@AuthenticationPrincipal Jwt jwt,
                                              @Valid @RequestBody InternalPointsChangeRequest request) {
        guard.requireClientId(jwt, "POST /internal/v1/points/spend");
        String appId = guard.requireAppId(jwt);
        guard.requireUserAuthorized(jwt, appId, request.userId());
        return pointsService.spend(appId, request);
    }

    @PostMapping("/refund")
    public InternalPointsChangeResponse refund(@AuthenticationPrincipal Jwt jwt,
                                               @Valid @RequestBody InternalPointsRefundRequest request) {
        guard.requireClientId(jwt, "POST /internal/v1/points/refund");
        String appId = guard.requireAppId(jwt);
        guard.requireUserAuthorized(jwt, appId, request.userId());
        return pointsService.refund(appId, request);
    }

    @GetMapping("/balance/{userId}")
    public PointsBalanceResponse balance(@AuthenticationPrincipal Jwt jwt,
                                         @PathVariable String userId) {
        guard.requireClientId(jwt, "GET /internal/v1/points/balance/{userId}");
        String appId = guard.requireAppId(jwt);
        guard.requireUserAuthorized(jwt, appId, userId);
        return pointsService.balance(userId);
    }
}
