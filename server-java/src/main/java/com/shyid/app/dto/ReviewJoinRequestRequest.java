package com.shyid.app.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

public record ReviewJoinRequestRequest(
        @NotBlank
        @Pattern(regexp = "APPROVED|REJECTED", message = "审批结果只能是 APPROVED 或 REJECTED")
        String decision
) {
}
