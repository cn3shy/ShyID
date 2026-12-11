package com.shyid.payment.controller;

import com.shyid.payment.service.PaymentService;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Channel server-to-server callback (design 7.3): signature-verified by the
 * provider, outside the session/CSRF scheme (see SecurityConfig).
 */
@RestController
@RequestMapping("/api/v1/payments/notify")
public class PaymentCallbackController {

    private final PaymentService paymentService;

    public PaymentCallbackController(PaymentService paymentService) {
        this.paymentService = paymentService;
    }

    @PostMapping("/{channel}")
    public String notify(@PathVariable String channel, @RequestBody String body) {
        return paymentService.handleNotify(channel, body);
    }
}
