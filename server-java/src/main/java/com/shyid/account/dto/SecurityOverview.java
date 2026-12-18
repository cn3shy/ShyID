package com.shyid.account.dto;

import java.util.List;

public record SecurityOverview(
        String email,
        boolean emailVerified,
        boolean passwordSet,
        boolean totpEnabled,
        boolean adminMfaRequired,
        boolean passkeyLoginEnabled,
        int passkeys,
        List<String> identities,
        String requestIpHash
) {
}
