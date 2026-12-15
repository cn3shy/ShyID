package com.shyid.admin.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record UpdateUserRequest(
        @Size(min = 1, max = 32) String displayName,
        @Email @Size(max = 255) String email,
        @Size(max = 280) String bio,
        @Pattern(regexp = "ACTIVE|DISABLED", message = "用户状态不正确") String status,
        @Pattern(regexp = "OWNER|ADMIN|DEVELOPER|USER", message = "角色不正确") String role
) {
}
