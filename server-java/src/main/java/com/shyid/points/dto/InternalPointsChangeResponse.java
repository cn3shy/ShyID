package com.shyid.points.dto;

public record InternalPointsChangeResponse(Long transactionId, long balanceAfter, boolean replayed) {
}
