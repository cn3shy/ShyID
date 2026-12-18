package com.shyid.account.dto;

public record AccountResult(
        boolean accepted,
        String message
) {
}
