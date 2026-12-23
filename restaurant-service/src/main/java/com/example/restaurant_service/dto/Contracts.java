package com.example.restaurant_service.dto;

import java.math.BigDecimal;
import java.util.List;

public final class Contracts {

    private Contracts() {
    }

    // Same records as order-service (Contracts.java) - do not change the field names.

    public record ItemQuantity(
            Long menuItemId,
            int quantity
    ) {
    }

    public record MenuValidationRequest(
            Long restaurantId,
            List<ItemQuantity> items
    ) {
    }

    public record MenuPrice(
            Long menuItemId,
            String name,
            BigDecimal unitPrice
    ) {
    }

    public record MenuValidationResponse(
            boolean valid,
            List<MenuPrice> items,
            String message
    ) {
    }
}