package com.shyid.vip.controller;

import com.shyid.common.web.PageResponse;
import com.shyid.vip.dto.AdminGrantRequest;
import com.shyid.vip.dto.AdminSubscriptionItem;
import com.shyid.vip.dto.VipPlanRequest;
import com.shyid.vip.dto.VipPlanResponse;
import com.shyid.vip.service.VipService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.User;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/admin/vip")
public class VipAdminController {

    private final VipService vipService;

    public VipAdminController(VipService vipService) {
        this.vipService = vipService;
    }

    @GetMapping("/plans")
    public List<VipPlanResponse> plans() {
        return vipService.listPlans();
    }

    @PostMapping("/plans")
    public ResponseEntity<VipPlanResponse> createPlan(
            @AuthenticationPrincipal User principal,
            @Valid @RequestBody VipPlanRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(vipService.createPlan(principal.getUsername(), request));
    }

    @PatchMapping("/plans/{planId}")
    public VipPlanResponse updatePlan(@AuthenticationPrincipal User principal,
                                      @PathVariable String planId,
                                      @Valid @RequestBody VipPlanRequest request) {
        return vipService.updatePlan(principal.getUsername(), planId, request);
    }

    @GetMapping("/subscriptions")
    public PageResponse<AdminSubscriptionItem> subscriptions(
            @RequestParam(required = false) String userId,
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int pageSize) {
        return vipService.listSubscriptions(userId, status, page, pageSize);
    }

    @PostMapping("/subscriptions")
    public ResponseEntity<AdminSubscriptionItem> grant(
            @AuthenticationPrincipal User principal,
            @Valid @RequestBody AdminGrantRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(vipService.grant(principal.getUsername(), request));
    }

    @PatchMapping("/subscriptions/{subscriptionId}")
    public AdminSubscriptionItem cancel(@AuthenticationPrincipal User principal,
                                        @PathVariable long subscriptionId,
                                        @RequestBody CancelRequest request) {
        if (!"cancel".equals(request.action())) {
            throw new com.shyid.common.error.ApiException(HttpStatus.BAD_REQUEST,
                    "unsupported_action", "订阅当前只支持 cancel 操作。");
        }
        return vipService.cancel(principal.getUsername(), subscriptionId);
    }

    public record CancelRequest(String action) {
    }
}
