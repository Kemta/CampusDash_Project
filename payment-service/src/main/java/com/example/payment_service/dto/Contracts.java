package com.example.payment_service.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public final class Contracts {

    private Contracts() {
    }

    // Same records as order-service (Contracts.java) - do not change the field names.

    public record QuoteRequest(
            Long customerId,
            BigDecimal subtotal,
            String couponCode
    ) {
    }

    public record QuoteResponse(
            BigDecimal discount,
            BigDecimal deliveryFee,
            BigDecimal total,
            String message
    ) {
    }

    // orderReference identifies the order for ever; orderId is what people see
    public record PaymentRequest(
            Long orderId,
            String orderReference,
            Long customerId,
            BigDecimal amount
    ) {
    }

    public record PaymentResponse(
            String status,
            String paymentId
    ) {
    }

    public record RefundResponse(
            String status
    ) {
    }

    // Added by this service (FR-23)

    public record Receipt(
            Long orderId,
            String paymentId,
            Long customerId,
            BigDecimal amount,
            String status,
            LocalDateTime paidAt,
            LocalDateTime refundedAt
    ) {
    }
}