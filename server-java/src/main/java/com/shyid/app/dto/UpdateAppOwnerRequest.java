package com.shyid.app.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record UpdateAppOwnerRequest(
        @NotBlank @Size(max = 36) String ownerUserId
) {
}
