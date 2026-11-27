package com.example.order_service.controller;

import com.example.order_service.dto.Contracts.*;
import com.example.order_service.model.*;
import com.example.order_service.service.Actor;
import com.example.order_service.service.OrderService;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api")
public class OrderController {

    private final OrderService service;

    public OrderController(OrderService service) {
        this.service = service;
    }

    // =========================
    // CART ENDPOINTS
    // =========================

    @GetMapping("/cart")
    public Cart getCart(
            HttpServletRequest request
    ) {

        return service.getCart(
                Actor.from(request)
        );
    }

    @PostMapping("/cart/items")
    public Cart addItem(
            HttpServletRequest request,
            @Valid @RequestBody AddItemRequest body
    ) {

        return service.addItem(
                Actor.from(request),
                body
        );
    }

    @PutMapping("/cart/items/{menuItemId}")
    public Cart changeQuantity(
            HttpServletRequest request,
            @PathVariable("menuItemId") Long menuItemId,
            @Valid @RequestBody QuantityRequest body
    ) {

        return service.changeQuantity(
                Actor.from(request),
                menuItemId,
                body.quantity()
        );
    }

    @DeleteMapping("/cart/items/{menuItemId}")
    public Cart removeItem(
            HttpServletRequest request,
            @PathVariable("menuItemId") Long menuItemId
    ) {

        return service.removeItem(
                Actor.from(request),
                menuItemId
        );
    }

    // =========================
    // ORDER ENDPOINTS
    // =========================

    @PostMapping("/orders")
    @ResponseStatus(HttpStatus.CREATED)
    public Order placeOrder(
            HttpServletRequest request,
            @Valid @RequestBody CheckoutRequest body
    ) {

        return service.placeOrder(
                Actor.from(request),
                body
        );
    }

    @PostMapping("/orders/{id}/retry-payment")
    public Order retryPayment(
            HttpServletRequest request,
            @PathVariable("id") Long id
    ) {

        return service.retryPayment(
                Actor.from(request),
                id
        );
    }

    @GetMapping("/orders/{id}")
    public Order getOrder(
            HttpServletRequest request,
            @PathVariable("id") Long id
    ) {

        return service.getOrder(
                Actor.from(request),
                id
        );
    }

    @GetMapping("/orders/history")
    public List<Order> getHistory(
            HttpServletRequest request
    ) {

        return service.getHistory(
                Actor.from(request)
        );
    }

    @GetMapping("/orders/restaurant")
    public List<Order> getRestaurantOrders(
            HttpServletRequest request
    ) {

        return service.getRestaurantOrders(
                Actor.from(request)
        );
    }

    @PutMapping("/orders/{id}/status")
    public Order updateStatus(
            HttpServletRequest request,
            @PathVariable("id") Long id,
            @Valid @RequestBody StatusRequest body
    ) {

        return service.updateStatus(
                Actor.from(request),
                id,
                body
        );
    }

    @PostMapping("/orders/{id}/cancel")
    public Order cancelOrder(
            HttpServletRequest request,
            @PathVariable("id") Long id
    ) {

        return service.cancelOrder(
                Actor.from(request),
                id
        );
    }

    // =========================
    // ADMIN ENDPOINTS
    // =========================

    @GetMapping("/admin/orders/reports")
    public Map<String, Object> getReports(
            HttpServletRequest request
    ) {

        return service.getReports(
                Actor.from(request)
        );
    }

    @GetMapping("/admin/audit")
    public List<AuditLog> getAuditLogs(
            HttpServletRequest request
    ) {

        return service.getAuditLogs(
                Actor.from(request)
        );
    }

    @GetMapping("/admin/audit/orders/{id}")
    public List<AuditLog> getOrderAuditLogs(
            HttpServletRequest request,
            @PathVariable("id") Long id
    ) {

        return service.getOrderAuditLogs(
                Actor.from(request),
                id
        );
    }
}
