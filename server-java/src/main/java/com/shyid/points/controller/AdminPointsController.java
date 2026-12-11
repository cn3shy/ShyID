package com.shyid.points.controller;

import com.shyid.points.dto.AdminAdjustRequest;
import com.shyid.points.dto.AdminPointsResponse;
import com.shyid.points.service.PointsService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.User;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin/points")
public class AdminPointsController {

    private final PointsService pointsService;

    public AdminPointsController(PointsService pointsService) {
        this.pointsService = pointsService;
    }

    @GetMapping("/{userId}")
    public AdminPointsResponse overview(@PathVariable String userId,
                                        @RequestParam(defaultValue = "1") int page,
                                        @RequestParam(defaultValue = "20") int pageSize) {
        var balance = pointsService.balance(userId);
        var ledger = pointsService.transactions(userId, page, pageSize);
        return new AdminPointsResponse(balance.balance(), ledger.items(), ledger.total(),
                ledger.page(), ledger.pageSize());
    }

    @PostMapping("/{userId}/adjust")
    public com.shyid.points.dto.PointsBalanceResponse adjust(
            @AuthenticationPrincipal User principal,
            @PathVariable String userId,
            @RequestHeader("Idempotency-Key") @NotBlank String idempotencyKey,
            @Valid @RequestBody AdminAdjustRequest request) {
        return pointsService.adminAdjust(principal.getUsername(), userId, request,
                idempotencyKey.trim());
    }
}
