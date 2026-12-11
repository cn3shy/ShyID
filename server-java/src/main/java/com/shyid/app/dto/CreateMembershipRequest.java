package com.shyid.app.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Admin adds a MANUAL membership. Role stays an app-defined string. */
public record CreateMembershipRequest(
        @NotBlank @Size(max = 36) String userId,
        @NotBlank @Size(min = 1, max = 32)
        @Pattern(regexp = "[a-zA-Z0-9_-]+", message = "角色只能是字母、数字、_ 或 -")
        String role
) {
}
