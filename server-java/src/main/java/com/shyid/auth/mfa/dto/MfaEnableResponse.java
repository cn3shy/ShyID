package com.shyid.auth.mfa.dto;

import java.util.List;

/** Recovery codes are returned exactly once, in the enable/regenerate response. */
public record MfaEnableResponse(List<String> recoveryCodes) {
}
