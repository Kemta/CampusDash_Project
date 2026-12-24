package com.example.payment_service.service;

import com.example.campusdashcommon.CurrentUser;
import com.example.campusdashcommon.Role;
import com.example.campusdashcommon.ApiException;
import com.example.payment_service.dto.Contracts.PaymentRequest;
import com.example.payment_service.dto.Contracts.PaymentResponse;
import com.example.payment_service.dto.Contracts.QuoteRequest;
import com.example.payment_service.dto.Contracts.QuoteResponse;
import com.example.payment_service.dto.Contracts.RefundResponse;
import com.example.payment_service.model.Payment;
import com.example.payment_service.model.PaymentStatus;
import com.example.payment_service.repository.PaymentRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PaymentServiceTest {

    private PaymentRepository repository;
    private PaymentService service;

    @BeforeEach
    void setUp() {
        repository = mock(PaymentRepository.class);
        service = new PaymentService(repository);
        ReflectionTestUtils.setField(service, "declineAbove", new BigDecimal("5000.00"));
        when(repository.save(any(Payment.class))).thenAnswer(call -> call.getArgument(0));
    }

    private Payment existing(long orderId, PaymentStatus status) {
        Payment payment = new Payment();
        payment.orderId = orderId;
        payment.orderReference = "ref-" + orderId;
        payment.customerId = 2L;
        payment.amount = new BigDecimal("100.00");
        payment.status = status;
        payment.paymentRef = status == PaymentStatus.FAILED ? null : "MOCK-PAY-ref-" + orderId;
        payment.createdAt = LocalDateTime.now();
        when(repository.findByOrderReference("ref-" + orderId)).thenReturn(Optional.of(payment));
        when(repository.findFirstByOrderIdOrderByIdDesc(orderId)).thenReturn(Optional.of(payment));
        return payment;
    }

    private void assertError(Runnable call, HttpStatus status, String code) {
        assertThatThrownBy(call::run)
                .isInstanceOfSatisfying(ApiException.class, error -> {
                    assertThat(error.getStatus()).isEqualTo(status);
                    assertThat(error.getCode()).isEqualTo(code);
                });
    }

    @Test
    void quoteReturnsOnlyTheSubtotal() {
        QuoteResponse result = service.calculateQuote(
                new QuoteRequest(1L, new BigDecimal("100"), "CAMPUS10"));

        assertThat(result.discount()).isEqualByComparingTo("0.00");
        assertThat(result.deliveryFee()).isEqualByComparingTo("0.00");
        assertThat(result.total()).isEqualByComparingTo("100.00");
    }

    @Test
    void payIsPaidForNormalCustomer() {
        PaymentResponse result = service.pay(new PaymentRequest(1L, "ref-1", 2L, new BigDecimal("100")));

        assertThat(result.status()).isEqualTo("PAID");
        assertThat(result.paymentId()).isEqualTo("MOCK-PAY-ref-1");
    }

    @Test
    void anAmountAboveTheLimitIsDeclined() {
        PaymentResponse result = service.pay(new PaymentRequest(2L, "ref-2", 2L, new BigDecimal("5000.01")));

        assertThat(result.status()).isEqualTo("FAILED");
        assertThat(result.paymentId()).isNull();
    }

    @Test
    void aDeclinedPaymentCanBeTriedAgain() {
        existing(3L, PaymentStatus.FAILED);

        assertThat(service.pay(new PaymentRequest(3L, "ref-3", 2L, new BigDecimal("100"))).status()).isEqualTo("PAID");
    }

    @Test
    void aPaymentIsNeverGivenToAnotherCustomerOrderOrAmount() {
        existing(1L, PaymentStatus.PAID); // order 1, customer 2, 100.00
        BigDecimal amount = new BigDecimal("100");

        assertError(() -> service.pay(new PaymentRequest(1L, "ref-1", 3L, amount)), HttpStatus.CONFLICT, "PAYMENT_MISMATCH");
        assertError(() -> service.pay(new PaymentRequest(9L, "ref-1", 2L, amount)), HttpStatus.CONFLICT, "PAYMENT_MISMATCH");
        assertError(() -> service.pay(new PaymentRequest(1L, "ref-1", 2L, BigDecimal.ONE)), HttpStatus.CONFLICT, "PAYMENT_MISMATCH");
        assertError(() -> service.pay(new PaymentRequest(1L, null, 2L, amount)), HttpStatus.BAD_REQUEST, "INVALID_PAYMENT");
        assertError(() -> service.refund(9L, "ref-1"), HttpStatus.NOT_FOUND, "PAYMENT_NOT_FOUND");
        verify(repository, never()).save(any(Payment.class));
    }

    @Test
    void onlyThePayingCustomerAndTheAdminSeeTheReceipt() {
        existing(1L, PaymentStatus.PAID); // customer 2

        assertThat(service.receiptFor(new CurrentUser(2L, Role.CUSTOMER, null), 1L).orderId()).isEqualTo(1L);
        assertThat(service.receiptFor(new CurrentUser(9L, Role.ADMIN, null), 1L).orderId()).isEqualTo(1L);
        assertError(() -> service.receiptFor(new CurrentUser(3L, Role.CUSTOMER, null), 1L),
                HttpStatus.FORBIDDEN, "NOT_YOUR_RECEIPT");
    }

    @Test
    void payingAnAlreadyPaidOrderDoesNotChargeAgain() {
        existing(1L, PaymentStatus.PAID);

        PaymentResponse result = service.pay(new PaymentRequest(1L, "ref-1", 2L, new BigDecimal("100")));

        assertThat(result.status()).isEqualTo("PAID");
        assertThat(result.paymentId()).isEqualTo("MOCK-PAY-ref-1");
        verify(repository, never()).save(any(Payment.class));
    }

    @Test
    void payRejectsAnInvalidAmount() {
        assertError(() -> service.pay(new PaymentRequest(1L, "ref-1", 2L, BigDecimal.ZERO)),
                HttpStatus.BAD_REQUEST, "INVALID_PAYMENT");
    }

    @Test
    void refundChangesPaidToRefunded() {
        Payment payment = existing(1L, PaymentStatus.PAID);

        RefundResponse result = service.refund(1L, "ref-1");

        assertThat(result.status()).isEqualTo("REFUNDED");
        assertThat(payment.status).isEqualTo(PaymentStatus.REFUNDED);
        assertThat(payment.refundedAt).isNotNull();
    }

    @Test
    void refundOfAnUnknownOrderIsNotFound() {
        assertError(() -> service.refund(555L, "ref-555"), HttpStatus.NOT_FOUND, "PAYMENT_NOT_FOUND");
    }

    @Test
    void refundOfAFailedPaymentIsNotPaid() {
        existing(2L, PaymentStatus.FAILED);

        assertThat(service.refund(2L, "ref-2").status()).isEqualTo("NOT_PAID");
    }

    @Test
    void receiptOfAFailedPaymentIsAConflict() {
        existing(2L, PaymentStatus.FAILED);

        assertError(() -> service.receipt(2L), HttpStatus.CONFLICT, "NO_RECEIPT");
    }

    @Test
    void receiptShowsTheRefund() {
        Payment payment = existing(1L, PaymentStatus.PAID);
        service.refund(1L, "ref-1");

        var receipt = service.receipt(1L);

        assertThat(receipt.status()).isEqualTo("REFUNDED");
        assertThat(receipt.refundedAt()).isEqualTo(payment.refundedAt);
        assertThat(receipt.amount()).isEqualByComparingTo("100.00");
    }
}