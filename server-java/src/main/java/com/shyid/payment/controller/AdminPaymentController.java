package com.shyid.payment.controller;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.shyid.common.web.PageResponse;
import com.shyid.payment.mapper.PaymentRefundMapper;
import com.shyid.payment.model.PaymentOrder;
import com.shyid.payment.model.PaymentRefund;
import com.shyid.payment.service.PaymentService;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.User;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/admin/vip")
public class AdminPaymentController {

    private final PaymentService paymentService;
    private final PaymentRefundMapper refundMapper;

    public AdminPaymentController(PaymentService paymentService, PaymentRefundMapper refundMapper) {
        this.paymentService = paymentService;
        this.refundMapper = refundMapper;
    }

    @GetMapping("/orders")
    public PageResponse<PaymentOrder> orders(
            @RequestParam(required = false) String userId,
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int pageSize) {
        return paymentService.listOrders(userId, status, page, pageSize);
    }

    @PostMapping("/orders/{orderId}/refunds")
    public ResponseEntity<PaymentRefund> refund(
            @AuthenticationPrincipal User principal,
            @PathVariable String orderId,
            @RequestBody RefundRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(paymentService.createRefund(principal.getUsername(), orderId,
                        request.amountCents(), request.reason()));
    }

    @GetMapping("/refunds")
    public List<PaymentRefund> refunds(@RequestParam(required = false) String orderId) {
        QueryWrapper<PaymentRefund> query = new QueryWrapper<PaymentRefund>()
                .orderByDesc("created_at");
        if (orderId != null && !orderId.isBlank()) {
            query.eq("order_id", orderId.trim());
        }
        return refundMapper.selectList(query);
    }

    public record RefundRequest(
            @NotNull @Min(1) @Max(100_000_000) Long amountCents,
            @NotBlank String reason
    ) {
    }
}
