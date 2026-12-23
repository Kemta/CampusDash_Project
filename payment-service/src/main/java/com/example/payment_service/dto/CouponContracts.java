package com.example.payment_service.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public final class CouponContracts {

    private CouponContracts() {
    }

    public record CouponRequest(
            @NotBlank String code,
            @NotNull @DecimalMin("1") @DecimalMax("100") BigDecimal percent,
            LocalDateTime expiresAt
    ) {
    }

    public record CouponCheck(
            String code,
            boolean valid,
            BigDecimal percent,
            String message
    ) {
    }
}