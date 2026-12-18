package com.shyid.auth.passkey.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record PasskeyRegistrationRequest(
        @Valid @NotNull PasskeyCredentialRequest credential,
        @NotBlank @Size(max = 255) String label
) {
}
