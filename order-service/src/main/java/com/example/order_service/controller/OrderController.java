package com.example.order_service.controller;

import com.example.campusdashcommon.CurrentUser;
import com.example.campusdashcommon.RequiresRole;
import com.example.campusdashcommon.Role;
import com.example.order_service.dto.Contracts.*;
import com.example.order_service.model.*;
import com.example.order_service.service.CartService;
import com.example.order_service.service.OrderReportService;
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

    private final CartService carts;
    private final OrderService service;
    private final OrderReportService reports;

    public OrderController(
            CartService carts,
            OrderService service,
            OrderReportService reports
    ) {
        this.carts = carts;
        this.service = service;
        this.reports = reports;
    }

    // =========================
    // CART ENDPOINTS
    // =========================

    @GetMapping("/cart")
    public Cart getCart(
            HttpServletRequest request
    ) {

        return carts.getCart(
                CurrentUser.from(request)
        );
    }

    @PostMapping("/cart/items")
    public Cart addItem(
            HttpServletRequest request,
            @Valid @RequestBody AddItemRequest body
    ) {

        return carts.addItem(
                CurrentUser.from(request),
                body
        );
    }

    @PutMapping("/cart/items/{menuItemId}")
    public Cart changeQuantity(
            HttpServletRequest request,
            @PathVariable("menuItemId") Long menuItemId,
            @Valid @RequestBody QuantityRequest body
    ) {

        return carts.changeQuantity(
                CurrentUser.from(request),
                menuItemId,
                body.quantity()
        );
    }

    @DeleteMapping("/cart/items/{menuItemId}")
    public Cart removeItem(
            HttpServletRequest request,
            @PathVariable("menuItemId") Long menuItemId
    ) {

        return carts.removeItem(
                CurrentUser.from(request),
                menuItemId
        );
    }

    @GetMapping("/cart/quote")
    public CartQuote quoteCart(
            HttpServletRequest request,
            @RequestParam(name = "couponCode", required = false)
            String couponCode
    ) {
        return carts.quoteCart(
                CurrentUser.from(request),
                couponCode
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
                CurrentUser.from(request),
                body
        );
    }

    @PostMapping("/orders/{id}/retry-payment")
    public Order retryPayment(
            HttpServletRequest request,
            @PathVariable("id") Long id
    ) {

        return service.retryPayment(
                CurrentUser.from(request),
                id
        );
    }

    @GetMapping("/orders/{id}")
    public Order getOrder(
            HttpServletRequest request,
            @PathVariable("id") Long id
    ) {

        return service.getOrder(
                CurrentUser.from(request),
                id
        );
    }

    @GetMapping("/orders/history")
    public List<Order> getHistory(
            HttpServletRequest request
    ) {

        return service.getHistory(
                CurrentUser.from(request)
        );
    }

    @GetMapping("/orders/restaurant")
    public List<Order> getRestaurantOrders(
            HttpServletRequest request
    ) {

        return service.getRestaurantOrders(
                CurrentUser.from(request)
        );
    }

    @RequiresRole(Role.RESTAURANT_STAFF)
    @PutMapping("/orders/{id}/status")
    public Order updateStatus(
            HttpServletRequest request,
            @PathVariable("id") Long id,
            @Valid @RequestBody StatusRequest body
    ) {

        return service.updateStatus(
                CurrentUser.from(request),
                id,
                body
        );
    }

    // Called by delivery-service when a courier accepts or delivers, so the
    // delivery and the order change together. Not reachable through the gateway.
    @RequiresRole(Role.COURIER)
    @PutMapping("/internal/orders/{id}/status")
    public Order updateDeliveryStatus(
            HttpServletRequest request,
            @PathVariable("id") Long id,
            @Valid @RequestBody StatusRequest body
    ) {
        return service.updateStatus(
                CurrentUser.from(request),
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
                CurrentUser.from(request),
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

        return reports.getReports(
                CurrentUser.from(request)
        );
    }

    @GetMapping("/admin/audit")
    public List<AuditLog> getAuditLogs(
            HttpServletRequest request
    ) {

        return reports.getAuditLogs(
                CurrentUser.from(request)
        );
    }

    @GetMapping("/admin/audit/orders/{id}")
    public List<AuditLog> getOrderAuditLogs(
            HttpServletRequest request,
            @PathVariable("id") Long id
    ) {

        return reports.getOrderAuditLogs(
                CurrentUser.from(request),
                id
        );
    }
}
