package com.shyid.app.dto;

import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record UpdateMembershipRequest(
        @Size(min = 1, max = 32)
        @Pattern(regexp = "[a-zA-Z0-9_-]+", message = "角色只能是字母、数字、_ 或 -")
        String role,
        @Pattern(regexp = "ACTIVE|DISABLED", message = "状态只能是 ACTIVE 或 DISABLED")
        String status
) {
}
