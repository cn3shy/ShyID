package com.shyid.integration.dto;

public record InternalUsageEventResponse(
        Long id,
        boolean replayed
) {
}
