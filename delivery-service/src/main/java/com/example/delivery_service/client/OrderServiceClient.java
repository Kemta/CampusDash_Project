package com.example.delivery_service.client;

import org.springframework.web.bind.annotation.GetMapping;
import com.example.delivery_service.model.OrderStatus;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;

/**
 * order-service (Member 1): {@code PUT /api/internal/orders/{id}/status}, called as the courier. order-service then checks
 * the assignment through {@code GET /api/deliveries/order/{orderId}}. Feign's own retryer stays disabled (Spring
 * Cloud default); retries are done by the RetryAspect.
 */
@FeignClient(name = "order-service", url = "${services.order.url}")
public interface OrderServiceClient {

    @PutMapping("/api/internal/orders/{id}/status")
    void updateStatus(@PathVariable("id") Long orderId,
                      @RequestHeader("X-User-Id") Long userId,
                      @RequestHeader("X-Role") String role,
                      @RequestBody StatusRequest request);

    @GetMapping("/api/orders/{id}")
    OrderState getOrder(@PathVariable("id") Long orderId,
                        @RequestHeader("X-User-Id") Long userId,
                        @RequestHeader("X-Role") String role);

    /** The part of order-service's Order that is needed here. */
    record OrderState(OrderStatus status, Long courierId) {
    }

    /** Same shape as order-service's {@code StatusRequest(status, reason)}. */
    record StatusRequest(OrderStatus status, String reason) {
    }
}
