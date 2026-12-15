package com.shyid.app.dto;

import jakarta.validation.constraints.Size;

import java.util.List;

public record UpdateClientRequest(
        Boolean enabled,
        List<@Size(max = 100) String> scopes
) {
}
