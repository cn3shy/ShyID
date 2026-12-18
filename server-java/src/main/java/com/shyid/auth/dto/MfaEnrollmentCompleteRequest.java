package com.shyid.auth.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record MfaEnrollmentCompleteRequest(
        @NotBlank @Size(max = 64) String mfaTicket,
        @NotBlank @Size(max = 16) String code
) {
}
