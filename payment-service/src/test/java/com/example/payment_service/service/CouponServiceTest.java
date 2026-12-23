package com.example.payment_service.service;

import com.example.campusdashcommon.ApiException;
import com.example.payment_service.dto.CouponContracts.CouponCheck;
import com.example.payment_service.dto.CouponContracts.CouponRequest;
import com.example.payment_service.model.Coupon;
import com.example.payment_service.model.CouponStatus;
import com.example.payment_service.repository.CouponRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class CouponServiceTest {

    private CouponRepository repository;
    private CouponService service;

    @BeforeEach
    void setUp() {
        repository = mock(CouponRepository.class);
        service = new CouponService(repository);
        when(repository.save(any(Coupon.class))).thenAnswer(call -> call.getArgument(0));
    }

    private Coupon stored(String code, CouponStatus status, LocalDateTime expiresAt) {
        Coupon coupon = new Coupon();
        coupon.code = code;
        coupon.percent = new BigDecimal("10");
        coupon.status = status;
        coupon.expiresAt = expiresAt;
        when(repository.findByCode(code)).thenReturn(Optional.of(coupon));
        return coupon;
    }

    @Test
    void createStoresTheCodeInUpperCaseAsActive() {
        Coupon coupon = service.create(new CouponRequest(" welcome20 ", new BigDecimal("20"), null));

        assertThat(coupon.code).isEqualTo("WELCOME20");
        assertThat(coupon.status).isEqualTo(CouponStatus.ACTIVE);
    }

    @Test
    void createRejectsADuplicateCode() {
        stored("WELCOME20", CouponStatus.ACTIVE, null);

        assertThatThrownBy(() ->
                service.create(new CouponRequest("welcome20", new BigDecimal("20"), null)))
                .isInstanceOfSatisfying(ApiException.class, error -> {
                    assertThat(error.getStatus()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(error.getCode()).isEqualTo("COUPON_EXISTS");
                });
    }

    @Test
    void activeCouponIsValid() {
        stored("CAMPUS10", CouponStatus.ACTIVE, null);

        CouponCheck check = service.check("campus10");

        assertThat(check.valid()).isTrue();
        assertThat(check.percent()).isEqualByComparingTo("10");
    }

    @Test
    void unknownCouponIsNotValid() {
        CouponCheck check = service.check("NOPE");

        assertThat(check.valid()).isFalse();
        assertThat(check.message()).isEqualTo("Coupon does not exist");
    }

    @Test
    void expiredCouponIsNotValid() {
        stored("OLD", CouponStatus.EXPIRED, null);

        CouponCheck check = service.check("OLD");

        assertThat(check.valid()).isFalse();
        assertThat(check.message()).isEqualTo("Coupon is expired");
    }

    @Test
    void couponPastItsExpiryTimeIsNotValid() {
        stored("LATE", CouponStatus.ACTIVE, LocalDateTime.now().minusMinutes(1));

        assertThat(service.check("LATE").valid()).isFalse();
    }

    @Test
    void blankCodeIsNotValid() {
        assertThat(service.check("  ").valid()).isFalse();
    }
}