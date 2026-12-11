package com.shyid.integration.dto;

import jakarta.validation.constraints.Size;

import java.util.List;

/** Batch usage reporting; each event is idempotent on (app_id, idempotency_key). */
public record InternalUsageBatchRequest(
        @Size(max = 1000) List<InternalUsageEventRequest> events
) {
}
