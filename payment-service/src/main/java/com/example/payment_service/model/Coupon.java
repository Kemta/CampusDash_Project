package com.example.payment_service.model;

import jakarta.persistence.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "coupons")
public class Coupon {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    // always stored in upper case
    @Column(nullable = false, unique = true)
    public String code;

    // e.g. 10 means 10%
    @Column(name = "discount_percent", nullable = false, precision = 5, scale = 2)
    public BigDecimal percent;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    public CouponStatus status;

    // optional: the coupon stops working after this time
    @Column(name = "expires_at")
    public LocalDateTime expiresAt;

    /** For the audit log. */
    public String describe() {
        return "code=" + code + ", percent=" + percent + ", status=" + status + ", expiresAt=" + expiresAt;
    }
}
