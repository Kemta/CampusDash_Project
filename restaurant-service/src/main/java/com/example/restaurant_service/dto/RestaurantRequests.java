package com.example.restaurant_service.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;

public final class RestaurantRequests {

    private RestaurantRequests() {
    }

    public record RestaurantRequest(
            @NotBlank String name,
            String description,
            String location
    ) {
    }

    public record MenuItemRequest(
            @NotBlank String name,
            String category,
            @NotNull @DecimalMin("0.01") BigDecimal price,
            Boolean available
    ) {
    }

    public record AvailabilityRequest(
            boolean available
    ) {
    }
}