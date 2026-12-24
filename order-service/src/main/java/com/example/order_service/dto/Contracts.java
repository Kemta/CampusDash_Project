package com.example.order_service.dto;

import com.example.order_service.model.OrderStatus;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public final class Contracts {

    private Contracts() {
    }

    // Customer requests

    public record AddItemRequest(
            @NotNull @Positive Long restaurantId,
            @NotNull @Positive Long menuItemId,
            @Min(1) @Max(100) int quantity
    ) {
    }

    public record QuantityRequest(
            @Min(1) @Max(100) int quantity
    ) {
    }

    public record CheckoutRequest(
            @NotNull @Positive Long locationId,
            String couponCode,
            @Future LocalDateTime scheduledTime
    ) {
    }

    public record StatusRequest(
            @NotNull OrderStatus status,
            String reason
    ) {
    }

    /** What the cart costs, shown before the customer confirms (UC-04, steps 3 and 4). */
    public record CartQuote(
            Long restaurantId,
            List<CartQuoteLine> items,
            BigDecimal subtotal,
            BigDecimal discount,
            BigDecimal deliveryFee,
            BigDecimal total,
            String message
    ) {
    }

    public record CartQuoteLine(
            Long menuItemId,
            String name,
            int quantity,
            BigDecimal unitPrice
    ) {
    }

    // Restaurant Service contracts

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

    // Payment Service contracts

    public record QuoteRequest(
            Long customerId,
            BigDecimal subtotal,
            String couponCode
    ) {
    }

    public record QuoteResponse(
            BigDecimal discount,
            BigDecimal deliveryFee,
            BigDecimal total,
            String message
    ) {
    }

    // orderReference: the order's unique reference, see Order

    public record PaymentRequest(
            Long orderId,
            String orderReference,
            Long customerId,
            BigDecimal amount
    ) {
    }

    public record PaymentResponse(
            String status,
            String paymentId
    ) {
    }

    public record RefundResponse(
            String status
    ) {
    }

    // Delivery Service contracts

    public record LocationResponse(
            Long id,
            boolean active
    ) {
    }

    public record DeliveryRequest(
            Long orderId,
            String orderReference,
            Long customerId,
            Long restaurantId,
            Long locationId,
            LocalDateTime scheduledTime
    ) {
    }

    public record DeliveryAssignment(
            Long orderId,
            Long courierId
    ) {
    }

    public record OrderNotice(
            Long orderId,
            String orderReference,
            Long customerId,
            Long restaurantId,
            Long courierId,
            OrderStatus status
    ) {
    }
}
