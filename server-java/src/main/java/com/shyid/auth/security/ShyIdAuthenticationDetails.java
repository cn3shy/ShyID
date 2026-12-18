package com.shyid.auth.security;

import java.io.Serializable;
import java.time.Instant;
import java.util.List;

public record ShyIdAuthenticationDetails(
        Instant authenticatedAt,
        List<String> methods,
        String acr,
        String sessionId
) implements Serializable {

    public ShyIdAuthenticationDetails {
        methods = methods == null ? List.of() : List.copyOf(methods);
    }

    public boolean hasMfa() {
        return methods.stream().anyMatch(method ->
                List.of("otp", "recovery", "hwk", "swk", "passkey").contains(method));
    }

    public boolean isPhishingResistant() {
        return methods.stream().anyMatch(method ->
                List.of("hwk", "swk", "passkey").contains(method));
    }

    public ShyIdAuthenticationDetails withSessionId(String value) {
        return new ShyIdAuthenticationDetails(authenticatedAt, methods, acr, value);
    }
}
