package com.example.payment_service;

import com.example.payment_service.model.Coupon;
import com.example.payment_service.model.CouponStatus;
import com.example.payment_service.repository.CouponRepository;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;

/** Sample data: CAMPUS10 is the coupon order-service's mock already uses. */
@Component
public class DataSeeder implements CommandLineRunner {

    private final CouponRepository couponRepository;

    public DataSeeder(CouponRepository couponRepository) {
        this.couponRepository = couponRepository;
    }

    @Override
    public void run(String... args) {
        if (couponRepository.findByCode("CAMPUS10").isPresent()) {
            return;
        }
        Coupon coupon = new Coupon();
        coupon.code = "CAMPUS10";
        coupon.percent = new BigDecimal("10");
        coupon.status = CouponStatus.ACTIVE;
        couponRepository.save(coupon);
    }
}