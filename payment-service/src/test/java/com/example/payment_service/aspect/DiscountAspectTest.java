package com.example.payment_service.aspect;

import com.example.campusdashcommon.ApiException;
import com.example.payment_service.client.StudentStatus;
import com.example.payment_service.dto.DiscountContracts.PricingRules;
import com.example.payment_service.service.DiscountRuleService;
import org.springframework.http.HttpStatus;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import com.example.payment_service.dto.Contracts.QuoteRequest;
import com.example.payment_service.dto.Contracts.QuoteResponse;
import com.example.payment_service.dto.CouponContracts.CouponCheck;
import com.example.payment_service.repository.PaymentRepository;
import com.example.payment_service.service.CouponService;
import com.example.payment_service.service.PaymentService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.aop.aspectj.annotation.AspectJProxyFactory;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class DiscountAspectTest {

    private static final long STUDENT = 57L;
    private static final long STAFF = 58L;

    private CouponService couponService;
    private DiscountRuleService rules;
    private StudentStatus students;
    private PaymentService proxy;

    @BeforeEach
    void setUp() {
        couponService = mock(CouponService.class);

        rules = mock(DiscountRuleService.class);
        students = mock(StudentStatus.class);
        when(rules.current()).thenReturn(new PricingRules(new BigDecimal("10"), new BigDecimal("10.00")));
        when(students.isStudent(STUDENT)).thenReturn(true);
        DiscountAspect aspect = new DiscountAspect(couponService, rules, students);

        AspectJProxyFactory factory =
                new AspectJProxyFactory(new PaymentService(mock(PaymentRepository.class)));
        factory.setProxyTargetClass(true);
        factory.addAspect(aspect);
        proxy = factory.getProxy();

        when(couponService.check("CAMPUS10")).thenReturn(
                new CouponCheck("CAMPUS10", true, new BigDecimal("10"), "Coupon is valid"));
        when(couponService.check("FAKE")).thenReturn(
                new CouponCheck("FAKE", false, null, "Coupon does not exist"));
        when(couponService.check("FULL")).thenReturn(
                new CouponCheck("FULL", true, new BigDecimal("100"), "Coupon is valid"));
    }

    private QuoteResponse quote(long customerId, String subtotal, String coupon) {
        return proxy.calculateQuote(new QuoteRequest(customerId, new BigDecimal(subtotal), coupon));
    }

    @Test
    void normalCustomerPaysSubtotalPlusDeliveryFee() {
        QuoteResponse result = quote(STAFF, "100", null);

        assertThat(result.discount()).isEqualByComparingTo("0.00");
        assertThat(result.deliveryFee()).isEqualByComparingTo("10.00");
        assertThat(result.total()).isEqualByComparingTo("110.00");
        assertThat(result.message()).isEqualTo("Standard price");
        verifyNoInteractions(couponService);
    }

    @Test
    void studentGetsStudentDiscount() {
        QuoteResponse result = quote(STUDENT, "100", null);

        assertThat(result.discount()).isEqualByComparingTo("10.00");
        assertThat(result.total()).isEqualByComparingTo("100.00");
        assertThat(result.message()).isEqualTo("Student discount applied");
    }

    @Test
    void validCouponIsApplied() {
        QuoteResponse result = quote(STAFF, "100", "CAMPUS10");

        assertThat(result.discount()).isEqualByComparingTo("10.00");
        assertThat(result.total()).isEqualByComparingTo("100.00");
        assertThat(result.message()).isEqualTo("Standard price; coupon applied");
    }

    @Test
    void studentAndCouponAreAdded() {
        QuoteResponse result = quote(STUDENT, "100", "CAMPUS10");

        assertThat(result.discount()).isEqualByComparingTo("20.00");
        assertThat(result.total()).isEqualByComparingTo("90.00");
    }

    @Test
    void invalidCouponIsIgnoredWithMessage() {
        QuoteResponse result = quote(STAFF, "100", "FAKE");

        assertThat(result.discount()).isEqualByComparingTo("0.00");
        assertThat(result.total()).isEqualByComparingTo("110.00");
        assertThat(result.message())
                .isEqualTo("Standard price; invalid coupon ignored (Coupon does not exist)");
    }

    @Test
    void discountNeverExceedsSubtotal() {
        // student 10% of 50 = 5, coupon 100% of 50 = 50 -> capped at 50
        QuoteResponse result = quote(STUDENT, "50", "FULL");

        assertThat(result.discount()).isEqualByComparingTo("50.00");
        assertThat(result.total()).isEqualByComparingTo("10.00");
    }

    @Test
    void rulesChangedByTheAdminApply() {
        when(rules.current()).thenReturn(new PricingRules(new BigDecimal("25"), new BigDecimal("5.00")));

        QuoteResponse result = quote(STUDENT, "100", null);
        assertThat(result.discount()).isEqualByComparingTo("25.00");
        assertThat(result.total()).isEqualByComparingTo("80.00");
    }

    @Test
    void whenTheStudentStatusIsUnknownNoWrongPriceIsQuoted() {
        when(students.isStudent(STUDENT)).thenThrow(
                new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "SERVICE_UNAVAILABLE", "down"));

        assertThatThrownBy(() -> quote(STUDENT, "100", null)).isInstanceOf(ApiException.class);
    }
}
