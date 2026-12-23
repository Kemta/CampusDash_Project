package com.example.payment_service.controller;

import com.example.campusdashcommon.CurrentUser;
import com.example.campusdashcommon.RequiresRole;
import com.example.campusdashcommon.Role;
import com.example.payment_service.dto.Contracts.*;
import com.example.payment_service.service.PaymentService;
import org.springframework.dao.DataIntegrityViolationException;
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
        try {
            return paymentService.pay(request);
        } catch (DataIntegrityViolationException sameRequestAtTheSameTime) {
            // the other request has saved the payment of this order: answer with that one
            return paymentService.pay(request);
        }
    }

    @PostMapping("/{orderId}/refund")
    public RefundResponse refund(@PathVariable("orderId") Long orderId,
                                 @RequestParam("reference") String orderReference) {
        return paymentService.refund(orderId, orderReference);
    }

    /** A customer sees only their own receipts; the admin sees all. */
    @RequiresRole({Role.CUSTOMER, Role.ADMIN})
    @GetMapping("/{orderId}/receipt")
    public Receipt receipt(@PathVariable("orderId") Long orderId) {
        return paymentService.receiptFor(CurrentUser.current(), orderId);
    }
}