package com.shyid.auth.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record RegisterRequest(
        @NotBlank @Size(max = 128) String inviteCode,
        @NotBlank @Size(min = 3, max = 24)
        @Pattern(regexp = "^[A-Za-z0-9_-]+$", message = "用户名只能包含字母、数字、_ 和 -")
        String username,
        @NotBlank @Size(min = 10, max = 128) String password,
        @Size(max = 32) String displayName
) {
}
