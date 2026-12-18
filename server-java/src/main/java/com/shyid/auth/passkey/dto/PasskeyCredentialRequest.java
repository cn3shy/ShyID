package com.shyid.auth.passkey.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record PasskeyCredentialRequest(
        @NotBlank @Size(max = 2048) String id,
        @NotBlank String type,
        @NotBlank @Size(max = 2048) String rawId,
        PasskeyResponseData response
) {
    public record PasskeyResponseData(
            String clientDataJSON,
            String attestationObject,
            String authenticatorData,
            String signature,
            String userHandle,
            java.util.List<String> transports
    ) {
    }
}
