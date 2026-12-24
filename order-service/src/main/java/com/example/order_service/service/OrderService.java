package com.example.order_service.service;

import com.example.campusdashcommon.CurrentUser;
import com.example.campusdashcommon.RequiresRole;
import com.example.campusdashcommon.Role;
import com.example.campusdashcommon.ApiException;
import com.example.campusdashcommon.Throttled;
import com.example.order_service.client.Integrations;
import com.example.order_service.dto.Contracts.*;
import com.example.order_service.model.*;
import com.example.order_service.repository.*;

import feign.FeignException;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Objects;

@Service
public class OrderService {

    private final CartService carts;
    private final OrderRepository orders;
    private final OrderWriter writer;
    private final Integrations integrations;
    private final MessageSender messages;
    private final KeyedLocks locks;

    public OrderService(
            CartService carts,
            OrderRepository orders,
            OrderWriter writer,
            Integrations integrations,
            MessageSender messages,
            KeyedLocks locks
    ) {
        this.carts = carts;
        this.orders = orders;
        this.writer = writer;
        this.integrations = integrations;
        this.messages = messages;
        this.locks = locks;
    }

    // =========================
    // PLACE ORDER
    // =========================

    // Rush-hour limit per restaurant (ThrottlingAspect).
    // The restaurant is the one of the customer's cart.
    @Throttled(key = "@cartRepository.findById(#actor.userId())"
            + ".orElse(null)?.restaurantId")
    @RequiresRole(Role.CUSTOMER)
    public Order placeOrder(
            CurrentUser actor,
            CheckoutRequest request
    ) {

        return locks.customer(actor.userId(), () ->
                placeOrderLocked(actor, request));
    }

    private Order placeOrderLocked(
            CurrentUser actor,
            CheckoutRequest request
    ) {

        carts.ensureNoPendingOrder(actor.userId());

        Cart cart = carts.getCart(actor);

        carts.requireItems(cart);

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

        Order order = carts.priceCart(actor, cart, request.couponCode());

        order.locationId = request.locationId();
        order.scheduledTime = request.scheduledTime();

        // Save the order before calling the payment service
        Order pending = writer.createPendingOrder(
                order, cart.version
        );

        return finishPayment(actor, pending);
    }

    @RequiresRole(Role.CUSTOMER)
    public Order retryPayment(
            CurrentUser actor,
            Long orderId
    ) {

        return locks.customer(actor.userId(), () ->
                retryPaymentLocked(actor, orderId));
    }

    private Order retryPaymentLocked(
            CurrentUser actor,
            Long orderId
    ) {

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

        return locks.order(orderId, () ->
                finishPayment(actor, requireOrder(orderId)));
    }

    private Order finishPayment(
            CurrentUser actor,
            Order order
    ) {

        PaymentResponse response;

        try {

            response = integrations.processPayment(
                    new PaymentRequest(
                            order.id,
                            order.reference,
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

        messages.sendNew(order.id);

        return completed;
    }

    // =========================
    // STATUS MANAGEMENT
    // =========================

    public Order updateStatus(
            CurrentUser actor,
            Long orderId,
            StatusRequest request
    ) {

        return locks.order(orderId, () ->
                updateStatusLocked(actor, orderId, request));
    }

    private Order updateStatusLocked(
            CurrentUser actor,
            Long orderId,
            StatusRequest request
    ) {

        Order order = requireOrder(orderId);

        OrderStatus next = request.status();

        Long courierId = null;

        if (actor.role() == Role.RESTAURANT_STAFF) {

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

        } else if (actor.role() == Role.COURIER) {

            if (next != OrderStatus.OUT_FOR_DELIVERY
                    && next != OrderStatus.DELIVERED) {

                throw new ResponseStatusException(
                        HttpStatus.FORBIDDEN,
                        "Courier cannot set this status"
                );
            }

            DeliveryAssignment assignment =
                    integrations.getAssignment(order);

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

            messages.retryFailed(orderId);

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
        }

        // The refund of a rejected order follows once the new status is saved.
        writer.changeStatus(
                orderId,
                next,
                actor.userId(),
                courierId,
                request.reason()
        );

        Order updated = requireOrder(orderId);

        messages.sendNew(orderId);

        return updated;
    }

    // =========================
    // CANCELLATION
    // =========================

    @RequiresRole(Role.CUSTOMER)
    public Order cancelOrder(
            CurrentUser actor,
            Long orderId
    ) {

        return locks.order(orderId, () ->
                cancelOrderLocked(actor, orderId));
    }

    private Order cancelOrderLocked(
            CurrentUser actor,
            Long orderId
    ) {

        Order order = requireOrder(orderId);

        requireCustomerOwnership(actor, order);

        if (order.status == OrderStatus.CANCELLED) {

            messages.retryFailed(orderId);

            return order;
        }

        if (!order.status.canMoveTo(OrderStatus.CANCELLED)) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Cancellation is only allowed before "
                            + "preparation starts"
            );
        }

        // First the status, then the refund: if the restaurant starts preparing at
        // the same moment, only one change is saved and nothing is refunded wrongly.
        writer.changeStatus(
                orderId,
                OrderStatus.CANCELLED,
                actor.userId(),
                null,
                null
        );

        Order cancelled = requireOrder(orderId);

        messages.sendNew(orderId);

        return cancelled;
    }

    // =========================
    // TRACKING AND HISTORY
    // =========================

    public Order getOrder(
            CurrentUser actor,
            Long orderId
    ) {

        Order order = requireOrder(orderId);

        boolean allowed = switch (actor.role()) {

            case CUSTOMER ->
                    Objects.equals(
                            actor.userId(),
                            order.customerId
                    );

            case RESTAURANT_STAFF ->
                    Objects.equals(
                            actor.restaurantId(),
                            order.restaurantId
                    ) && order.status !=
                            OrderStatus.PENDING_PAYMENT;

            case COURIER ->
                    Objects.equals(
                            actor.userId(),
                            order.courierId
                    );

            case ADMIN -> true;

        };

        if (!allowed) {

            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "You cannot access this order"
            );
        }

        return order;
    }

    @RequiresRole(Role.CUSTOMER)
    public List<Order> getHistory(CurrentUser actor) {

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

    @RequiresRole(Role.RESTAURANT_STAFF)
    public List<Order> getRestaurantOrders(
            CurrentUser actor
    ) {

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
            CurrentUser actor,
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
}
