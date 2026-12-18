package com.shyid.account.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ResetPasswordRequest(
        @NotBlank @Size(max = 160) String token,
        @NotBlank @Size(min = 10, max = 128) String newPassword
) {
}
