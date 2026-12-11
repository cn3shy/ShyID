package com.shyid.vip.controller;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.shyid.vip.dto.EntitlementsResponse;
import com.shyid.vip.dto.VipPlanResponse;
import com.shyid.vip.dto.VipStatusResponse;
import com.shyid.vip.mapper.VipPlanMapper;
import com.shyid.vip.model.VipPlan;
import com.shyid.vip.service.VipService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.User;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1")
public class VipUserController {

    private final VipService vipService;
    private final VipPlanMapper planMapper;

    public VipUserController(VipService vipService, VipPlanMapper planMapper) {
        this.vipService = vipService;
        this.planMapper = planMapper;
    }

    @GetMapping("/me/vip")
    public VipStatusResponse myVip(@AuthenticationPrincipal User principal) {
        return vipService.statusFor(principal.getUsername());
    }

    @GetMapping("/me/entitlements")
    public EntitlementsResponse myEntitlements(@AuthenticationPrincipal User principal) {
        return vipService.entitlementsFor(principal.getUsername());
    }

    /** Purchasable plans (active, priced); purchase flow lands in S5. */
    @GetMapping("/vip/plans")
    public List<VipPlanResponse> purchasablePlans() {
        return planMapper.selectList(new QueryWrapper<VipPlan>()
                        .eq("active", true).gt("price_cents", 0)
                        .orderByDesc("level")).stream()
                .map(plan -> new VipPlanResponse(plan.getId(), plan.getName(), plan.getLevel(),
                        plan.getDescription(), plan.getDurationDays(), plan.getPriceCents(),
                        plan.getCurrency(), "{}", "{}", true, plan.getSort(), plan.getCreatedAt()))
                .toList();
    }
}
