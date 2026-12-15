package com.shyid.admin.dto;

import jakarta.validation.constraints.Pattern;

public record UpdateUserRequest(
        @Pattern(regexp = "ACTIVE|DISABLED", message = "用户状态不正确") String status,
        @Pattern(regexp = "OWNER|ADMIN|DEVELOPER|USER", message = "角色不正确") String role
) {
}
