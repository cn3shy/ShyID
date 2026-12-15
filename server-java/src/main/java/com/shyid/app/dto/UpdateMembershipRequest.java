package com.shyid.app.dto;

import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.List;

public record UpdateMembershipRequest(
        @Size(min = 1, max = 4) List<@Pattern(regexp = "USER|DEVELOPER|ADMIN|OWNER",
                message = "身份只能是 USER、DEVELOPER、ADMIN 或 OWNER") String> roles,
        @Pattern(regexp = "ACTIVE|DISABLED", message = "状态只能是 ACTIVE 或 DISABLED")
        String status
) {
}
