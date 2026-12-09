package com.shyid.common.error;

public record ApiError(String error, String message, String requestId) {
}
