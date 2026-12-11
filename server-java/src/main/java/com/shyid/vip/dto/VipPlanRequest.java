package com.shyid.vip.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.Map;

/** Admin create/update of a VIP plan. benefits values are free-form JSON. */
public record VipPlanRequest(
        String id,
        @NotBlank @Size(max = 64) String name,
        @Min(0) @Max(1000) Integer level,
        @Size(max = 512) String description,
        @Min(1) @Max(3650) Integer durationDays,
        @Min(0) Long priceCents,
        @Pattern(regexp = "[A-Z]{3}", message = "币种用三位 ISO 代码，如 CNY") String currency,
        Map<String, Object> benefits,
        Map<String, Object> appEntitlements,
        Boolean active,
        @Min(0) Integer sort
) {
}
