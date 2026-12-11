package com.shyid.payment.dto;

public record OrderCreatedResponse(
        String orderId,
        String orderNo,
        long amountCents,
        String currency,
        String channel,
        String payParams
) {
}
