package com.shyid.integration.dto;

public record InternalUsageSummaryItem(
        String eventType,
        long events,
        long sumQuantity
) {
}
