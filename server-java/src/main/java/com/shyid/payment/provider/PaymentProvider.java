package com.shyid.payment.provider;

import com.shyid.payment.model.PaymentOrder;
import com.shyid.payment.model.PaymentRefund;
import com.shyid.vip.model.VipPlan;

/**
 * Payment channel abstraction (design 7.3). Real WECHAT / ALIPAY
 * implementations are wired when merchant credentials are provisioned;
 * unconfigured channels cannot be selected at order creation.
 */
public interface PaymentProvider {

    String channel();

    boolean isConfigured();

    /** Payment and refund notifications share one endpoint; classify first. */
    String classifyCallback(String body);

    /** Payment parameters for the frontend (QR link / JSAPI payload / …). */
    String createPayment(PaymentOrder order, VipPlan plan);

    ParsedCallback parsePaymentCallback(String body);

    /** Submits the refund to the channel; returns the channel refund number. */
    String submitRefund(PaymentOrder order, PaymentRefund refund, VipPlan plan);

    ParsedCallback parseRefundCallback(String body);

    /** Reconciliation backstop: query the channel for refund state. */
    String queryRefund(PaymentRefund refund);

    record ParsedCallback(
            String orderNo,
            String channelTradeNo,
            String channelRefundNo,
            Long amountCents,
            String currency,
            boolean success
    ) {
    }
}
