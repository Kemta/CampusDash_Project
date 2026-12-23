package com.example.payment_service.model;

import jakarta.persistence.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "payments")
public class Payment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    // one payment record per order
    @Column(name = "order_id", nullable = false, unique = true)
    public Long orderId;

    @Column(name = "customer_id", nullable = false)
    public Long customerId;

    @Column(nullable = false, precision = 10, scale = 2)
    public BigDecimal amount;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    public PaymentStatus status;

    // e.g. MOCK-PAY-12, null when the payment failed
    @Column(name = "payment_ref")
    public String paymentRef;

    @Column(name = "created_at", nullable = false)
    public LocalDateTime createdAt;

    @Column(name = "refunded_at")
    public LocalDateTime refundedAt;
}