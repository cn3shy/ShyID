package com.shyid.points.controller;

import com.shyid.common.web.PageResponse;
import com.shyid.points.dto.CheckinResponse;
import com.shyid.points.dto.PointTransactionItem;
import com.shyid.points.dto.PointsBalanceResponse;
import com.shyid.points.service.PointsService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.User;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/points")
public class PointsController {

    private final PointsService pointsService;

    public PointsController(PointsService pointsService) {
        this.pointsService = pointsService;
    }

    @GetMapping("/me")
    public PointsBalanceResponse myBalance(@AuthenticationPrincipal User principal) {
        return pointsService.balance(principal.getUsername());
    }

    @GetMapping("/transactions")
    public PageResponse<PointTransactionItem> myTransactions(
            @AuthenticationPrincipal User principal,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int pageSize) {
        return pointsService.transactions(principal.getUsername(), page, pageSize);
    }

    @PostMapping("/checkin")
    public CheckinResponse checkin(@AuthenticationPrincipal User principal) {
        return pointsService.checkin(principal.getUsername());
    }
}
