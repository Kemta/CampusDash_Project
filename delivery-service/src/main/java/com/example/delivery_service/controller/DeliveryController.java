package com.example.delivery_service.controller;

import com.example.delivery_service.dto.Contracts.CreateDeliveryRequest;
import com.example.delivery_service.dto.Contracts.DeliveryResponse;
import com.example.delivery_service.dto.Contracts.DeliveryStatusUpdateRequest;
import com.example.delivery_service.security.Actor;
import com.example.delivery_service.security.Role;
import com.example.delivery_service.service.DeliveryService;

import io.swagger.v3.oas.annotations.Operation;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/deliveries")
public class DeliveryController {

    private final DeliveryService deliveries;

    public DeliveryController(DeliveryService deliveries) {
        this.deliveries = deliveries;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Create the delivery request of a READY order (FR-25)",
            description = "Called by order-service. Repeating it for the same order returns the existing request.")
    public DeliveryResponse create(@Valid @RequestBody CreateDeliveryRequest request) {
        return deliveries.create(request);
    }

    @GetMapping("/available")
    @Operation(summary = "Delivery requests waiting for a courier (FR-26). COURIER or ADMIN.")
    public List<DeliveryResponse> available(HttpServletRequest request) {
        Actor.from(request).requireRole(Role.COURIER, Role.ADMIN);
        return deliveries.listAvailable();
    }

    @GetMapping("/order/{orderId}")
    @Operation(summary = "The delivery of an order",
            description = "Called by order-service to check which courier a delivery is assigned to.")
    public DeliveryResponse byOrder(@PathVariable("orderId") Long orderId) {
        return deliveries.getByOrder(orderId);
    }

    @PostMapping("/{id}/accept")
    @Operation(summary = "Accept a delivery request (FR-27, UC-12). COURIER.",
            description = "Assigns the delivery to the caller and sets the order OUT_FOR_DELIVERY. "
                    + "409 DELIVERY_ALREADY_ASSIGNED when another courier was first.")
    public DeliveryResponse accept(@PathVariable("id") Long id, HttpServletRequest request) {
        Actor courier = Actor.from(request);
        courier.requireRole(Role.COURIER);
        return deliveries.accept(id, courier.userId());
    }

    @PutMapping("/{id}/status")
    @Operation(summary = "Update the delivery status (FR-28, UC-13). Assigned COURIER.",
            description = "Body {\"status\":\"DELIVERED\"}. Sets the order DELIVERED and notifies customer, "
                    + "restaurant and courier.")
    public DeliveryResponse updateStatus(@PathVariable("id") Long id,
                                         @Valid @RequestBody DeliveryStatusUpdateRequest body,
                                         HttpServletRequest request) {
        Actor courier = Actor.from(request);
        courier.requireRole(Role.COURIER);
        return deliveries.updateStatus(id, body.status(), courier.userId());
    }
}
