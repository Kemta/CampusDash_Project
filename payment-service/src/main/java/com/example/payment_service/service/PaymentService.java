package com.example.payment_service.service;

import com.example.campusdashcommon.Atomic;
import com.example.campusdashcommon.CurrentUser;
import com.example.campusdashcommon.Role;
import com.example.campusdashcommon.ApiException;
import com.example.payment_service.dto.Contracts.*;
import com.example.payment_service.model.Payment;
import com.example.payment_service.model.PaymentStatus;
import com.example.payment_service.repository.PaymentRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;

@Service
public class PaymentService {

    private final PaymentRepository paymentRepository;

    // Mock rule, the same for every customer: amounts above the "card limit" are declined.
    @Value("${campusdash.payment.decline-above:5000.00}")
    private BigDecimal declineAbove;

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

    /**
     * FR-20: mock payment. Asking again for an order that is already paid never charges twice, and an order's payment
     * is never given to another customer, order or amount.
     */
    @Atomic
    public PaymentResponse pay(PaymentRequest request) {

        if (request.orderId() == null || request.customerId() == null
                || request.orderReference() == null || request.orderReference().isBlank()
                || request.amount() == null || request.amount().signum() <= 0) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_PAYMENT",
                    "orderId, orderReference, customerId and a positive amount are required.");
        }

        BigDecimal amount = request.amount().setScale(2, RoundingMode.HALF_UP);
        Payment payment = paymentRepository.findByOrderReference(request.orderReference()).orElse(null);

        if (payment != null && !(payment.orderId.equals(request.orderId())
                && payment.customerId.equals(request.customerId())
                && payment.amount.compareTo(amount) == 0)) {
            throw new ApiException(HttpStatus.CONFLICT, "PAYMENT_MISMATCH",
                    "This order reference already has a payment of another order, customer or amount.");
        }

        if (payment != null && payment.status != PaymentStatus.FAILED) {
            return toResponse(payment);
        }

        if (payment == null) {
            payment = new Payment();
            payment.orderReference = request.orderReference();
            payment.orderId = request.orderId();
            payment.customerId = request.customerId();
            payment.amount = amount;
        }

        boolean fails = request.amount().compareTo(declineAbove) > 0;

        payment.status = fails ? PaymentStatus.FAILED : PaymentStatus.PAID;
        payment.paymentRef = fails ? null : "MOCK-PAY-" + request.orderReference();
        payment.createdAt = LocalDateTime.now();

        return toResponse(paymentRepository.save(payment));
    }

    /** FR-23: refund when an order is cancelled or rejected. Safe to call twice. */
    @Atomic
    public RefundResponse refund(Long orderId, String orderReference) {

        Payment payment = paymentRepository.findByOrderReference(orderReference)
                .filter(found -> found.orderId.equals(orderId))
                .orElseThrow(() -> notFound(orderId));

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

    /** FR-23: the receipt, for the customer who paid or the admin. */
    public Receipt receiptFor(CurrentUser viewer, Long orderId) {
        Payment payment = find(orderId);
        if (viewer.role() != Role.ADMIN && !viewer.userId().equals(payment.customerId)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "NOT_YOUR_RECEIPT",
                    "This receipt belongs to another customer.");
        }
        return receipt(orderId);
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
        return paymentRepository.findFirstByOrderIdOrderByIdDesc(orderId).orElseThrow(() -> notFound(orderId));
    }

    private static ApiException notFound(Long orderId) {
        return new ApiException(HttpStatus.NOT_FOUND, "PAYMENT_NOT_FOUND", "No payment for order " + orderId);
    }

    private PaymentResponse toResponse(Payment payment) {
        return new PaymentResponse(payment.status.name(), payment.paymentRef);
    }
}