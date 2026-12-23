package com.example.payment_service.service;

import com.example.campusdashcommon.ApiException;
import com.example.payment_service.dto.Contracts.*;
import com.example.payment_service.model.Payment;
import com.example.payment_service.model.PaymentStatus;
import com.example.payment_service.repository.PaymentRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;

@Service
public class PaymentService {

    private final PaymentRepository paymentRepository;

    // mock rule: payments of this customer always fail
    @Value("${campusdash.payment.fail-customer-id:99}")
    private long failCustomerId;

    public PaymentService(PaymentRepository paymentRepository) {
        this.paymentRepository = paymentRepository;
    }

    /**
     * The base quote: only the subtotal. The student discount, coupon and delivery fee
     * are added by DiscountAspect (Stage 4), not here.
     */
    public QuoteResponse calculateQuote(QuoteRequest request) {

        if (request.subtotal() == null || request.subtotal().signum() < 0) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_SUBTOTAL",
                    "Subtotal is required and cannot be negative.");
        }

        BigDecimal subtotal = request.subtotal().setScale(2, RoundingMode.HALF_UP);
        BigDecimal zero = BigDecimal.ZERO.setScale(2);

        return new QuoteResponse(zero, zero, subtotal, "Standard price");
    }

    /** FR-20: mock payment. Asking again for an order that is already paid never charges twice. */
    @Transactional
    public PaymentResponse pay(PaymentRequest request) {

        if (request.orderId() == null || request.customerId() == null
                || request.amount() == null || request.amount().signum() <= 0) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_PAYMENT",
                    "orderId, customerId and a positive amount are required.");
        }

        Payment payment = paymentRepository.findByOrderId(request.orderId()).orElse(null);

        if (payment != null && payment.status != PaymentStatus.FAILED) {
            return toResponse(payment);
        }

        if (payment == null) {
            payment = new Payment();
            payment.orderId = request.orderId();
        }

        boolean fails = request.customerId() == failCustomerId;

        payment.customerId = request.customerId();
        payment.amount = request.amount().setScale(2, RoundingMode.HALF_UP);
        payment.status = fails ? PaymentStatus.FAILED : PaymentStatus.PAID;
        payment.paymentRef = fails ? null : "MOCK-PAY-" + request.orderId();
        payment.createdAt = LocalDateTime.now();

        return toResponse(paymentRepository.save(payment));
    }

    /** FR-23: refund when an order is cancelled or rejected. Safe to call twice. */
    @Transactional
    public RefundResponse refund(Long orderId) {

        Payment payment = find(orderId);

        if (payment.status == PaymentStatus.FAILED) {
            return new RefundResponse("NOT_PAID");
        }

        if (payment.status == PaymentStatus.PAID) {
            payment.status = PaymentStatus.REFUNDED;
            payment.refundedAt = LocalDateTime.now();
            paymentRepository.save(payment);
        }

        return new RefundResponse("REFUNDED");
    }

    /** FR-23 */
    public Receipt receipt(Long orderId) {

        Payment payment = find(orderId);

        if (payment.status == PaymentStatus.FAILED) {
            throw new ApiException(HttpStatus.CONFLICT, "NO_RECEIPT",
                    "The payment of order " + orderId + " failed, so there is no receipt.");
        }

        return new Receipt(payment.orderId, payment.paymentRef, payment.customerId,
                payment.amount, payment.status.name(), payment.createdAt, payment.refundedAt);
    }

    private Payment find(Long orderId) {
        return paymentRepository.findByOrderId(orderId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND,
                        "PAYMENT_NOT_FOUND", "No payment for order " + orderId));
    }

    private PaymentResponse toResponse(Payment payment) {
        return new PaymentResponse(payment.status.name(), payment.paymentRef);
    }
}