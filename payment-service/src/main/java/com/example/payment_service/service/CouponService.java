package com.example.payment_service.service;

import com.example.campusdashcommon.Atomic;
import com.example.campusdashcommon.AuditedAction;
import com.example.campusdashcommon.ApiException;
import com.example.payment_service.dto.CouponContracts.CouponCheck;
import com.example.payment_service.dto.CouponContracts.CouponRequest;
import com.example.payment_service.model.Coupon;
import com.example.payment_service.model.CouponStatus;
import com.example.payment_service.repository.CouponRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;

@Service
public class CouponService {

    private static final String DESCRIBE =
            "@couponRepository.findByCode(#code.trim().toUpperCase()).orElse(null)?.describe()";

    private final CouponRepository couponRepository;

    public CouponService(CouponRepository couponRepository) {
        this.couponRepository = couponRepository;
    }

    /** FR-24: create a coupon (starts ACTIVE). */
    @Atomic
    @AuditedAction(action = "COUPON_CREATED", target = "COUPON", id = "#result.code", after = "#result.describe()")
    public Coupon create(CouponRequest request) {
        String code = normalize(request.code());

        if (couponRepository.findByCode(code).isPresent()) {
            throw new ApiException(HttpStatus.CONFLICT, "COUPON_EXISTS",
                    "A coupon with code " + code + " already exists.");
        }
        if (request.expiresAt() != null && !request.expiresAt().isAfter(LocalDateTime.now())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_EXPIRY",
                    "expiresAt must be in the future.");
        }

        Coupon coupon = new Coupon();
        coupon.code = code;
        coupon.percent = request.percent();
        coupon.status = CouponStatus.ACTIVE;
        coupon.expiresAt = request.expiresAt();
        return couponRepository.save(coupon);
    }

    public List<Coupon> list() {
        return couponRepository.findAll();
    }

    /** FR-24 */
    @Atomic
    @AuditedAction(action = "COUPON_ACTIVATED", target = "COUPON", id = "#result.code", before = DESCRIBE,
            after = "#result.describe()")
    public Coupon activate(String code) {
        Coupon coupon = find(code);
        if (coupon.expiresAt != null && !coupon.expiresAt.isAfter(LocalDateTime.now())) {
            throw new ApiException(HttpStatus.CONFLICT, "COUPON_PAST_EXPIRY",
                    "The coupon's expiry time has passed, so it cannot be activated.");
        }
        coupon.status = CouponStatus.ACTIVE;
        return couponRepository.save(coupon);
    }

    /** FR-24 */
    @Atomic
    @AuditedAction(action = "COUPON_EXPIRED", target = "COUPON", id = "#result.code", before = DESCRIBE,
            after = "#result.describe()")
    public Coupon expire(String code) {
        Coupon coupon = find(code);
        coupon.status = CouponStatus.EXPIRED;
        return couponRepository.save(coupon);
    }

    /** FR-21: never throws, so an unknown code is a normal answer. */
    public CouponCheck check(String rawCode) {

        if (rawCode == null || rawCode.isBlank()) {
            return new CouponCheck(null, false, null, "No coupon given");
        }

        String code = normalize(rawCode);
        Coupon coupon = couponRepository.findByCode(code).orElse(null);

        if (coupon == null) {
            return new CouponCheck(code, false, null, "Coupon does not exist");
        }
        if (coupon.status != CouponStatus.ACTIVE) {
            return new CouponCheck(code, false, null, "Coupon is expired");
        }
        if (coupon.expiresAt != null && !coupon.expiresAt.isAfter(LocalDateTime.now())) {
            return new CouponCheck(code, false, null, "Coupon is expired");
        }
        return new CouponCheck(code, true, coupon.percent, "Coupon is valid");
    }

    private Coupon find(String code) {
        return couponRepository.findByCode(normalize(code))
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND,
                        "COUPON_NOT_FOUND", "Coupon not found: " + code));
    }

    private String normalize(String code) {
        return code.trim().toUpperCase(Locale.ROOT);
    }
}