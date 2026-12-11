package com.shyid.payment.controller;

import com.shyid.payment.dto.OrderCreatedResponse;
import com.shyid.payment.dto.VipOrderRequest;
import com.shyid.payment.model.PaymentOrder;
import com.shyid.payment.service.PaymentService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.User;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/vip/orders")
public class VipOrderController {

    private final PaymentService paymentService;

    public VipOrderController(PaymentService paymentService) {
        this.paymentService = paymentService;
    }

    @PostMapping
    public ResponseEntity<OrderCreatedResponse> create(
            @AuthenticationPrincipal User principal,
            @Valid @RequestBody VipOrderRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(paymentService.createOrder(principal.getUsername(), request));
    }

    @GetMapping
    public List<PaymentOrder> myOrders(@AuthenticationPrincipal User principal) {
        return paymentService.myOrders(principal.getUsername());
    }
}
