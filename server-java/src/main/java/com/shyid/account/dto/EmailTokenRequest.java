package com.shyid.account.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record EmailTokenRequest(
        @NotBlank @Size(max = 160) String token
) {
}
