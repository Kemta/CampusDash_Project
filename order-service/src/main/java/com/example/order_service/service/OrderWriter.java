package com.example.order_service.service;

import com.example.campusdashcommon.Atomic;
import com.example.campusdashcommon.Audited;
import com.example.campusdashcommon.AuditAspect;

import com.example.order_service.dto.Contracts.AddItemRequest;
import com.example.order_service.model.*;
import com.example.order_service.repository.*;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.util.Objects;

@Service
public class OrderWriter {

    private final CartRepository carts;
    private final OrderRepository orders;
    private final OutgoingMessageRepository messages;

    public OrderWriter(
            CartRepository carts,
            OrderRepository orders,
            OutgoingMessageRepository messages
    ) {
        this.carts = carts;
        this.orders = orders;
        this.messages = messages;
    }

    @Atomic
    public Cart addItem(
            Long customerId,
            AddItemRequest request
    ) {

        Cart cart = carts.findById(customerId)
                .orElseGet(() -> new Cart(customerId));

        if (!cart.items.isEmpty()
                && !Objects.equals(
                cart.restaurantId,
                request.restaurantId()
        )) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Cart contains items from another restaurant"
            );
        }

        cart.restaurantId = request.restaurantId();

        CartItem existing = cart.items.stream()
                .filter(item -> Objects.equals(
                        item.menuItemId,
                        request.menuItemId()
                ))
                .findFirst()
                .orElse(null);

        if (existing != null) {

            int quantity = existing.quantity
                    + request.quantity();

            if (quantity > 100) {

                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "Maximum item quantity is 100"
                );
            }

            existing.quantity = quantity;

        } else {

            cart.items.add(new CartItem(
                    request.menuItemId(),
                    request.quantity()
            ));
        }

        return carts.save(cart);
    }

    @Atomic
    public Cart changeQuantity(
            Long customerId,
            Long menuItemId,
            int quantity
    ) {

        Cart cart = requireCart(customerId);

        CartItem item = cart.items.stream()
                .filter(value -> Objects.equals(
                        value.menuItemId, menuItemId
                ))
                .findFirst()
                .orElseThrow(() ->
                        new ResponseStatusException(
                                HttpStatus.NOT_FOUND,
                                "Cart item not found"
                        )
                );

        item.quantity = quantity;

        return carts.save(cart);
    }

    @Atomic
    public Cart removeItem(
            Long customerId,
            Long menuItemId
    ) {

        Cart cart = requireCart(customerId);

        boolean removed = cart.items.removeIf(
                item -> Objects.equals(
                        item.menuItemId,
                        menuItemId
                )
        );

        if (!removed) {

            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Cart item not found"
            );
        }

        if (cart.items.isEmpty()) {
            cart.restaurantId = null;
        }

        return carts.save(cart);
    }

    @Atomic
    public Order createPendingOrder(Order order, Long cartVersion) {

        // The cart must still be the one that was priced.
        carts.findByCustomerId(order.customerId)
                .filter(cart -> Objects.equals(cart.version, cartVersion))
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.CONFLICT,
                        "The cart was changed or already ordered. "
                                + "Check it and try again."
                ));

        // OrderService checked this too, but another instance may have been faster.
        orders.findFirstByCustomerIdAndStatus(
                order.customerId, OrderStatus.PENDING_PAYMENT
        ).ifPresent(pending -> {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Resolve pending payment for order "
                            + pending.id + " first"
            );
        });

        order.status = OrderStatus.PENDING_PAYMENT;

        return orders.saveAndFlush(order);
    }

    @Atomic
    @Audited
    public AuditAspect.Event completePayment(
            Long orderId,
            String paymentId,
            Long actorId
    ) {

        Order order = requireOrder(orderId);

        OrderStatus oldStatus = order.status;

        if (!oldStatus.canMoveTo(OrderStatus.PLACED)) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Order is not awaiting payment"
            );
        }

        order.paymentId = paymentId;
        order.status = OrderStatus.PLACED;

        orders.save(order);

        carts.deleteById(order.customerId);

        saveMessages(order);

        return new AuditAspect.Event(
                order.id,
                actorId,
                "ORDER_PLACED",
                oldStatus.name(),
                order.status.name()
        );
    }

    @Atomic
    public void discardPendingOrder(Long orderId) {

        Order order = requireOrder(orderId);

        if (order.status != OrderStatus.PENDING_PAYMENT) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Only unpaid pending orders can be discarded"
            );
        }

        orders.delete(order);
    }

    @Atomic
    @Audited
    public AuditAspect.Event changeStatus(
            Long orderId,
            OrderStatus nextStatus,
            Long actorId,
            Long courierId,
            String reason
    ) {

        Order order = requireOrder(orderId);

        OrderStatus oldStatus = order.status;

        if (!oldStatus.canMoveTo(nextStatus)) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Invalid transition from "
                            + oldStatus + " to " + nextStatus
            );
        }

        order.status = nextStatus;

        if (nextStatus == OrderStatus.OUT_FOR_DELIVERY) {
            order.courierId = courierId;
        }

        if (nextStatus == OrderStatus.REJECTED) {
            order.rejectionReason = reason;
        }

        // The version column of Order lets only one of two concurrent changes
        // through, so an order is never both cancelled and in preparation.
        orders.save(order);

        saveMessages(order);

        return new AuditAspect.Event(
                order.id,
                actorId,
                "STATUS_CHANGED",
                oldStatus.name(),
                nextStatus.name()
        );
    }

    // What the other services must know about the new status, saved in the same
    // transaction as that status. MessageSender sends it after the commit.
    private void saveMessages(Order order) {

        if (order.status == OrderStatus.REJECTED
                || order.status == OrderStatus.CANCELLED) {

            saveMessage(order, OutgoingMessage.Type.REFUND);
        }

        if (order.status == OrderStatus.READY) {
            saveMessage(order, OutgoingMessage.Type.DELIVERY);
        }

        saveMessage(order, OutgoingMessage.Type.NOTIFICATION);
    }

    private void saveMessage(Order order, OutgoingMessage.Type type) {

        messages.save(new OutgoingMessage(
                order.id, type, order.status
        ));
    }

    private Cart requireCart(Long customerId) {

        return carts.findById(customerId)
                .orElseThrow(() ->
                        new ResponseStatusException(
                                HttpStatus.NOT_FOUND,
                                "Cart not found"
                        )
                );
    }

    private Order requireOrder(Long orderId) {

        return orders.findById(orderId)
                .orElseThrow(() ->
                        new ResponseStatusException(
                                HttpStatus.NOT_FOUND,
                                "Order not found"
                        )
                );
    }
}
