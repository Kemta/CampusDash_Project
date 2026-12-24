package com.example.payment_service.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;

public final class DiscountContracts {

    private DiscountContracts() {
    }

    /** The current rules, and the body to change them. */
    public record PricingRules(
            @NotNull @DecimalMin("0") @DecimalMax("100") @Digits(integer = 3, fraction = 2) BigDecimal studentPercent,
            @NotNull @DecimalMin("0") @Digits(integer = 6, fraction = 2) BigDecimal deliveryFee
    ) {
    }
}
