package com.shyid.auth.dto;

import java.util.List;

public record MfaLoginResponse(
        LoginResponse login,
        List<String> recoveryCodes
) {
}
