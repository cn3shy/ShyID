package com.shyid.payment.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

public record VipOrderRequest(
        @NotBlank String planId,
        @NotBlank @Pattern(regexp = "[A-Z_]+", message = "渠道标识为大写字母")
        String channel
) {
}
