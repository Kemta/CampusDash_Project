package com.example.payment_service.controller;

import com.example.payment_service.dto.Contracts.*;
import com.example.payment_service.service.PaymentService;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/payments")
public class PaymentController {

    private final PaymentService paymentService;

    public PaymentController(PaymentService paymentService) {
        this.paymentService = paymentService;
    }

    @PostMapping("/quote")
    public QuoteResponse quote(@RequestBody QuoteRequest request) {
        return paymentService.calculateQuote(request);
    }

    @PostMapping
    public PaymentResponse pay(@RequestBody PaymentRequest request) {
        return paymentService.pay(request);
    }

    @PostMapping("/{orderId}/refund")
    public RefundResponse refund(@PathVariable("orderId") Long orderId) {
        return paymentService.refund(orderId);
    }

    @GetMapping("/{orderId}/receipt")
    public Receipt receipt(@PathVariable("orderId") Long orderId) {
        return paymentService.receipt(orderId);
    }
}