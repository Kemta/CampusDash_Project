package com.example.payment_service.aspect;

import com.example.payment_service.dto.Contracts.QuoteRequest;
import com.example.payment_service.dto.Contracts.QuoteResponse;
import com.example.payment_service.dto.CouponContracts.CouponCheck;
import com.example.payment_service.service.CouponService;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

/**
 * DiscountAspect (Requirements 5.2, FR-15, FR-21, FR-22): @Around PaymentService.calculateQuote.
 * The service returns only the subtotal; this aspect adds the student discount, the coupon discount
 * and the delivery fee, so the pricing rules are not mixed into the business code.
 */
@Aspect
@Component
@Order(-50)
public class DiscountAspect {

    private static final BigDecimal HUNDRED = new BigDecimal("100");

    private final CouponService couponService;

    @Value("${campusdash.discount.student-percent:10}")
    private BigDecimal studentPercent;

    // no user service to ask yet, so students are a configured list of customer ids
    @Value("${campusdash.discount.student-customer-ids:1}")
    private List<Long> studentCustomerIds;

    @Value("${campusdash.discount.delivery-fee:10.00}")
    private BigDecimal deliveryFee;

    public DiscountAspect(CouponService couponService) {
        this.couponService = couponService;
    }

    @Around("execution(* com.example.payment_service.service.PaymentService.calculateQuote(..))")
    public Object applyDiscounts(ProceedingJoinPoint joinPoint) throws Throwable {

        QuoteResponse base = (QuoteResponse) joinPoint.proceed();
        QuoteRequest request = (QuoteRequest) joinPoint.getArgs()[0];

        BigDecimal subtotal = base.total();
        BigDecimal discount = BigDecimal.ZERO;
        String message = base.message();

        // FR-22: student discount
        if (request.customerId() != null && studentCustomerIds.contains(request.customerId())) {
            discount = discount.add(percentOf(subtotal, studentPercent));
            message = "Student discount applied";
        }

        // FR-21: coupon
        if (request.couponCode() != null && !request.couponCode().isBlank()) {
            CouponCheck coupon = couponService.check(request.couponCode());
            if (coupon.valid()) {
                discount = discount.add(percentOf(subtotal, coupon.percent()));
                message += "; coupon applied";
            } else {
                message += "; invalid coupon ignored (" + coupon.message() + ")";
            }
        }

        // the discount can never be more than the subtotal
        discount = discount.min(subtotal).setScale(2, RoundingMode.HALF_UP);

        BigDecimal fee = deliveryFee.setScale(2, RoundingMode.HALF_UP);
        BigDecimal total = subtotal.subtract(discount).add(fee);

        return new QuoteResponse(discount, fee, total, message);
    }

    private BigDecimal percentOf(BigDecimal amount, BigDecimal percent) {
        return amount.multiply(percent).divide(HUNDRED, 2, RoundingMode.HALF_UP);
    }
}