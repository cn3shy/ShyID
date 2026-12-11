package com.shyid.points.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Refund of a previous APP spend. The ledger idempotency key is composed
 * server-side as refund:{originalId}:{requestId} (design 6.2); each refund
 * request needs its own requestId.
 */
public record InternalPointsRefundRequest(
        @NotBlank @Size(max = 36) String userId,
        @NotNull @Min(1) @Max(1_000_000) Long amount,
        @NotNull Long originalTransactionId,
        @NotBlank @Size(max = 128) String requestId,
        @Size(max = 255) String note
) {
}
