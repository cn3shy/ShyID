package com.shyid.auth.passkey.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

public record PasskeyLoginRequest(
        @Valid @NotNull PasskeyCredentialRequest credential
) {
}
