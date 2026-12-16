package com.example.order_service.service;

import com.example.campusdashcommon.ApiException;
import com.example.campusdashcommon.Throttled;
import com.example.order_service.client.Integrations;
import com.example.order_service.dto.Contracts.*;
import com.example.order_service.model.*;
import com.example.order_service.repository.*;

import feign.FeignException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

@Service
public class OrderService {

    private static final Logger log =
            LoggerFactory.getLogger(OrderService.class);

    private final CartRepository carts;
    private final OrderRepository orders;
    private final AuditLogRepository auditLogs;
    private final OrderWriter writer;
    private final Integrations integrations;

    public OrderService(
            CartRepository carts,
            OrderRepository orders,
            AuditLogRepository auditLogs,
            OrderWriter writer,
            Integrations integrations
    ) {
        this.carts = carts;
        this.orders = orders;
        this.auditLogs = auditLogs;
        this.writer = writer;
        this.integrations = integrations;
    }

    // =========================
    // CART MANAGEMENT
    // =========================

    public Cart getCart(Actor actor) {

        actor.require("CUSTOMER");

        return carts.findById(actor.userId())
                .orElseGet(() ->
                        new Cart(actor.userId())
                );
    }

    public synchronized Cart addItem(
            Actor actor,
            AddItemRequest request
    ) {

        actor.require("CUSTOMER");

        ensureNoPendingOrder(actor.userId());

        return writer.addItem(
                actor.userId(), request
        );
    }

    public synchronized Cart changeQuantity(
            Actor actor,
            Long menuItemId,
            int quantity
    ) {

        actor.require("CUSTOMER");

        ensureNoPendingOrder(actor.userId());

        return writer.changeQuantity(
                actor.userId(),
                menuItemId,
                quantity
        );
    }

    public synchronized Cart removeItem(
            Actor actor,
            Long menuItemId
    ) {

        actor.require("CUSTOMER");

        ensureNoPendingOrder(actor.userId());

        return writer.removeItem(
                actor.userId(), menuItemId
        );
    }

    // =========================
    // PLACE ORDER
    // =========================

    // Rush-hour limit per restaurant (ThrottlingAspect).
    // The restaurant is the one of the customer's cart.
    @Throttled(key = "@cartRepository.findById(#actor.userId())"
            + ".orElse(null)?.restaurantId")
    public synchronized Order placeOrder(
            Actor actor,
            CheckoutRequest request
    ) {

        actor.require("CUSTOMER");

        ensureNoPendingOrder(actor.userId());

        Cart cart = getCart(actor);

        if (cart.items.isEmpty()) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Cart is empty"
            );
        }

        LocationResponse location =
                integrations.getLocation(
                        request.locationId()
                );

        if (location == null || !location.active()
                || !Objects.equals(
                location.id(),
                request.locationId()
        )) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Invalid campus delivery location"
            );
        }

        List<ItemQuantity> requestedItems = cart.items
                .stream()
                .map(item -> new ItemQuantity(
                        item.menuItemId,
                        item.quantity
                ))
                .toList();

        MenuValidationResponse validation =
                integrations.validateItems(
                        new MenuValidationRequest(
                                cart.restaurantId,
                                requestedItems
                        )
                );

        if (validation == null || !validation.valid()) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    validation == null
                            ? "Menu validation failed"
                            : validation.message()
            );
        }

        if (validation.items() == null) {
            throw invalidRemoteResponse();
        }

        Map<Long, MenuPrice> prices = new HashMap<>();

        for (MenuPrice price : validation.items()) {

            if (price == null
                    || price.menuItemId() == null
                    || prices.put(
                    price.menuItemId(), price
            ) != null) {

                throw invalidRemoteResponse();
            }
        }

        if (prices.size() != cart.items.size()) {
            throw invalidRemoteResponse();
        }

        Order order = new Order();

        order.customerId = actor.userId();
        order.restaurantId = cart.restaurantId;
        order.locationId = request.locationId();
        order.couponCode = request.couponCode();
        order.scheduledTime = request.scheduledTime();
        order.createdAt = LocalDateTime.now();

        BigDecimal subtotal = BigDecimal.ZERO;

        for (CartItem item : cart.items) {

            MenuPrice price = prices.get(item.menuItemId);

            if (price == null
                    || !validMoney(price.unitPrice())) {

                throw invalidRemoteResponse();
            }

            OrderItem orderItem = new OrderItem(
                    item.menuItemId,
                    price.name(),
                    item.quantity,
                    price.unitPrice()
            );

            order.items.add(orderItem);

            subtotal = subtotal.add(
                    price.unitPrice().multiply(
                            BigDecimal.valueOf(
                                    item.quantity
                            )
                    )
            );
        }

        QuoteResponse quote =
                integrations.calculateQuote(
                        new QuoteRequest(
                                actor.userId(),
                                subtotal,
                                request.couponCode()
                        )
                );

        if (quote == null
                || !validMoney(quote.discount())
                || !validMoney(quote.deliveryFee())
                || !validMoney(quote.total())
                || quote.discount().compareTo(subtotal) > 0) {

            throw invalidRemoteResponse();
        }

        BigDecimal expectedTotal = subtotal
                .subtract(quote.discount())
                .add(quote.deliveryFee());

        if (expectedTotal.compareTo(quote.total()) != 0) {
            throw invalidRemoteResponse();
        }

        order.subtotal = subtotal;
        order.discount = quote.discount();
        order.deliveryFee = quote.deliveryFee();
        order.total = quote.total();
        order.pricingMessage = quote.message();

        // Save the order before calling the payment service
        Order pending = writer.createPendingOrder(order);

        return finishPayment(actor, pending);
    }

    public synchronized Order retryPayment(
            Actor actor,
            Long orderId
    ) {

        actor.require("CUSTOMER");

        Order order = requireOrder(orderId);

        requireCustomerOwnership(actor, order);

        if (order.status == OrderStatus.PLACED) {
            return order;
        }

        if (order.status != OrderStatus.PENDING_PAYMENT) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Order is not awaiting payment"
            );
        }

        return finishPayment(actor, order);
    }

    private Order finishPayment(
            Actor actor,
            Order order
    ) {

        PaymentResponse response;

        try {

            response = integrations.processPayment(
                    new PaymentRequest(
                            order.id,
                            order.customerId,
                            order.total
                    )
            );

        } catch (ApiException | FeignException exception) {

            // order stays PENDING_PAYMENT so the customer can retry it
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "Payment result uncertain. Retry order "
                            + order.id,
                    exception
            );
        }

        if (response != null
                && "FAILED".equals(response.status())) {

            writer.discardPendingOrder(order.id);

            throw new ResponseStatusException(
                    HttpStatus.PAYMENT_REQUIRED,
                    "Payment failed. Cart has been preserved."
            );
        }

        if (response == null
                || !"PAID".equals(response.status())
                || response.paymentId() == null
                || response.paymentId().isBlank()) {

            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "Payment result uncertain. Retry order "
                            + order.id
            );
        }

        writer.completePayment(
                order.id,
                response.paymentId(),
                actor.userId()
        );

        Order completed = requireOrder(order.id);

        dispatchStatus(completed);

        return completed;
    }

    // =========================
    // STATUS MANAGEMENT
    // =========================

    public synchronized Order updateStatus(
            Actor actor,
            Long orderId,
            StatusRequest request
    ) {

        Order order = requireOrder(orderId);

        OrderStatus next = request.status();

        Long courierId = null;

        if ("RESTAURANT_STAFF".equals(actor.role())) {

            if (!Objects.equals(
                    actor.restaurantId(),
                    order.restaurantId
            )) {

                throw new ResponseStatusException(
                        HttpStatus.FORBIDDEN,
                        "Order belongs to another restaurant"
                );
            }

            if (next != OrderStatus.ACCEPTED
                    && next != OrderStatus.REJECTED
                    && next != OrderStatus.PREPARING
                    && next != OrderStatus.READY) {

                throw new ResponseStatusException(
                        HttpStatus.FORBIDDEN,
                        "Restaurant staff cannot set this status"
                );
            }

        } else if ("COURIER".equals(actor.role())) {

            if (next != OrderStatus.OUT_FOR_DELIVERY
                    && next != OrderStatus.DELIVERED) {

                throw new ResponseStatusException(
                        HttpStatus.FORBIDDEN,
                        "Courier cannot set this status"
                );
            }

            DeliveryAssignment assignment =
                    integrations.getAssignment(orderId);

            if (assignment == null
                    || !Objects.equals(
                    assignment.orderId(), orderId
            )
                    || !Objects.equals(
                    assignment.courierId(),
                    actor.userId()
            )) {

                throw new ResponseStatusException(
                        HttpStatus.FORBIDDEN,
                        "Delivery is not assigned to this courier"
                );
            }

            if (order.courierId != null
                    && !Objects.equals(
                    order.courierId,
                    actor.userId()
            )) {

                throw new ResponseStatusException(
                        HttpStatus.FORBIDDEN,
                        "Order is assigned to another courier"
                );
            }

            courierId = actor.userId();

        } else {

            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Only restaurant staff or couriers "
                            + "can update order status"
            );
        }

        // Repeating the same update will not create
        // another audit record or refund.
        if (order.status == next) {

            dispatchStatus(order);

            return order;
        }

        if (!order.status.canMoveTo(next)) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Invalid transition from "
                            + order.status + " to " + next
            );
        }

        if (next == OrderStatus.REJECTED) {

            if (request.reason() == null
                    || request.reason().isBlank()) {

                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "A rejection reason is required"
                );
            }

            refund(order);
        }

        writer.changeStatus(
                orderId,
                next,
                actor.userId(),
                courierId,
                request.reason()
        );

        Order updated = requireOrder(orderId);

        dispatchStatus(updated);

        return updated;
    }

    // =========================
    // CANCELLATION
    // =========================

    public synchronized Order cancelOrder(
            Actor actor,
            Long orderId
    ) {

        actor.require("CUSTOMER");

        Order order = requireOrder(orderId);

        requireCustomerOwnership(actor, order);

        if (order.status == OrderStatus.CANCELLED) {

            dispatchStatus(order);

            return order;
        }

        if (!order.status.canMoveTo(OrderStatus.CANCELLED)) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Cancellation is only allowed before "
                            + "preparation starts"
            );
        }

        refund(order);

        writer.changeStatus(
                orderId,
                OrderStatus.CANCELLED,
                actor.userId(),
                null,
                null
        );

        Order cancelled = requireOrder(orderId);

        dispatchStatus(cancelled);

        return cancelled;
    }

    private void refund(Order order) {

        RefundResponse response =
                integrations.refund(order.id);

        if (response == null
                || !"REFUNDED".equals(response.status())) {

            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "Refund was not confirmed"
            );
        }
    }

    // =========================
    // TRACKING AND HISTORY
    // =========================

    public Order getOrder(
            Actor actor,
            Long orderId
    ) {

        Order order = requireOrder(orderId);

        boolean allowed = switch (actor.role()) {

            case "CUSTOMER" ->
                    Objects.equals(
                            actor.userId(),
                            order.customerId
                    );

            case "RESTAURANT_STAFF" ->
                    Objects.equals(
                            actor.restaurantId(),
                            order.restaurantId
                    ) && order.status !=
                            OrderStatus.PENDING_PAYMENT;

            case "COURIER" ->
                    Objects.equals(
                            actor.userId(),
                            order.courierId
                    );

            case "ADMIN" -> true;

            default -> false;
        };

        if (!allowed) {

            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "You cannot access this order"
            );
        }

        return order;
    }

    public List<Order> getHistory(Actor actor) {

        actor.require("CUSTOMER");

        return orders
                .findByCustomerIdOrderByCreatedAtDesc(
                        actor.userId()
                )
                .stream()
                .filter(order ->
                        order.status !=
                                OrderStatus.PENDING_PAYMENT
                )
                .toList();
    }

    public List<Order> getRestaurantOrders(
            Actor actor
    ) {

        actor.require("RESTAURANT_STAFF");

        if (actor.restaurantId() == null) {

            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Restaurant ID is required"
            );
        }

        return orders
                .findByRestaurantIdOrderByCreatedAtDesc(
                        actor.restaurantId()
                )
                .stream()
                .filter(order ->
                        order.status !=
                                OrderStatus.PENDING_PAYMENT
                )
                .toList();
    }

    // =========================
    // ADMIN REPORTS
    // =========================

    public Map<String, Object> getReports(Actor actor) {

        actor.require("ADMIN");

        List<Order> allOrders = orders.findAll()
                .stream()
                .filter(order ->
                        order.status !=
                                OrderStatus.PENDING_PAYMENT
                )
                .toList();

        Map<Long, Long> ordersPerRestaurant =
                allOrders.stream()
                        .collect(Collectors.groupingBy(
                                order -> order.restaurantId,
                                TreeMap::new,
                                Collectors.counting()
                        ));

        Map<Integer, Long> ordersPerHour =
                allOrders.stream()
                        .collect(Collectors.groupingBy(
                                order ->
                                        order.createdAt.getHour(),
                                TreeMap::new,
                                Collectors.counting()
                        ));

        BigDecimal revenue = allOrders.stream()
                .filter(order ->
                        order.status != OrderStatus.CANCELLED
                                && order.status !=
                                OrderStatus.REJECTED
                )
                .map(order -> order.total)
                .reduce(
                        BigDecimal.ZERO,
                        BigDecimal::add
                );

        long delivered = allOrders.stream()
                .filter(order ->
                        order.status == OrderStatus.DELIVERED
                )
                .count();

        Map<String, Object> report =
                new LinkedHashMap<>();

        report.put("totalOrders", allOrders.size());
        report.put("deliveredOrders", delivered);
        report.put("ordersPerRestaurant", ordersPerRestaurant);
        report.put("ordersPerHour", ordersPerHour);
        report.put("revenue", revenue);

        return report;
    }

    public List<AuditLog> getAuditLogs(Actor actor) {

        actor.require("ADMIN");

        return auditLogs
                .findAllByOrderByTimestampDesc();
    }

    public List<AuditLog> getOrderAuditLogs(
            Actor actor,
            Long orderId
    ) {

        actor.require("ADMIN");

        return auditLogs
                .findByOrderIdOrderByTimestampAsc(
                        orderId
                );
    }

    // =========================
    // HELPER METHODS
    // =========================

    private Order requireOrder(Long orderId) {

        return orders.findById(orderId)
                .orElseThrow(() ->
                        new ResponseStatusException(
                                HttpStatus.NOT_FOUND,
                                "Order not found"
                        )
                );
    }

    private void requireCustomerOwnership(
            Actor actor,
            Order order
    ) {

        if (!Objects.equals(
                actor.userId(), order.customerId
        )) {

            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Order belongs to another customer"
            );
        }
    }

    private void ensureNoPendingOrder(Long customerId) {

        orders.findFirstByCustomerIdAndStatus(
                customerId,
                OrderStatus.PENDING_PAYMENT
        ).ifPresent(order -> {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Resolve pending payment for order "
                            + order.id + " first"
            );
        });
    }

    private boolean validMoney(BigDecimal amount) {

        return amount != null
                && amount.signum() >= 0
                && amount.stripTrailingZeros().scale() <= 2
                && amount.compareTo(
                new BigDecimal("999999999999.99")
        ) <= 0;
    }

    private ResponseStatusException invalidRemoteResponse() {

        return new ResponseStatusException(
                HttpStatus.BAD_GATEWAY,
                "Invalid response from collaborating service"
        );
    }

    private void dispatchStatus(Order order) {

        // External calls run after database commit.
        if (order.status == OrderStatus.READY) {

            try {

                integrations.createDelivery(order);

            } catch (RuntimeException exception) {

                log.warn(
                        "Delivery creation failed for order {}",
                        order.id,
                        exception
                );
            }
        }

        try {

            integrations.notifyStatus(order);

        } catch (RuntimeException exception) {

            log.warn(
                    "Notification failed for order {}",
                    order.id,
                    exception
            );
        }
    }
}
