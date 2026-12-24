package com.example.order_service.client;

import com.example.order_service.dto.Contracts.*;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.*;

public final class RemoteClients {

    private RemoteClients() {
    }

    @FeignClient(
            name = "restaurant-service",
            url = "${services.restaurant.url}"
    )
    public interface RestaurantClient {

        @PostMapping("/api/menu/validate")
        MenuValidationResponse validateItems(
                @RequestBody MenuValidationRequest request
        );
    }

    @FeignClient(
            name = "payment-service",
            url = "${services.payment.url}"
    )
    public interface PaymentClient {

        @PostMapping("/api/payments/quote")
        QuoteResponse calculateQuote(
                @RequestBody QuoteRequest request
        );

        @PostMapping("/api/payments")
        PaymentResponse processPayment(
                @RequestBody PaymentRequest request
        );

        @PostMapping("/api/payments/{orderId}/refund")
        RefundResponse refund(
                @PathVariable("orderId") Long orderId,
                @RequestParam("reference") String orderReference
        );
    }

    @FeignClient(
            name = "delivery-service",
            url = "${services.delivery.url}"
    )
    public interface DeliveryClient {

        @GetMapping("/api/locations/{id}")
        LocationResponse getLocation(
                @PathVariable("id") Long id
        );

        @PostMapping("/api/deliveries")
        void createDelivery(
                @RequestBody DeliveryRequest request
        );

        @GetMapping("/api/deliveries/order/{orderId}")
        DeliveryAssignment getAssignment(
                @PathVariable("orderId") Long orderId,
                @RequestParam("reference") String orderReference
        );

        @PostMapping("/api/notifications")
        void sendNotification(
                @RequestBody OrderNotice notice
        );
    }
}
