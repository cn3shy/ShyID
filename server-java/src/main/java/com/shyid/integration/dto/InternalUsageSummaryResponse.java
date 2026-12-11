package com.shyid.integration.dto;

import java.time.Instant;
import java.util.List;

public record InternalUsageSummaryResponse(
        String appId,
        Instant from,
        Instant to,
        List<InternalUsageSummaryItem> items
) {
}
