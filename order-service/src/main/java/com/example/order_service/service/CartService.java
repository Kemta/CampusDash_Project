package com.example.order_service.service;

import com.example.campusdashcommon.CurrentUser;
import com.example.campusdashcommon.RequiresRole;
import com.example.campusdashcommon.Role;
import com.example.order_service.client.Integrations;
import com.example.order_service.dto.Contracts.*;
import com.example.order_service.model.*;
import com.example.order_service.repository.*;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.*;

/** The customer's cart and its price. OrderService turns it into an order. */
@Service
public class CartService {

    private final CartRepository carts;
    private final OrderRepository orders;
    private final OrderWriter writer;
    private final Integrations integrations;
    private final KeyedLocks locks;

    public CartService(
            CartRepository carts,
            OrderRepository orders,
            OrderWriter writer,
            Integrations integrations,
            KeyedLocks locks
    ) {
        this.carts = carts;
        this.orders = orders;
        this.writer = writer;
        this.integrations = integrations;
        this.locks = locks;
    }

    @RequiresRole(Role.CUSTOMER)
    public Cart getCart(CurrentUser actor) {

        return carts.findById(actor.userId())
                .orElseGet(() ->
                        new Cart(actor.userId())
                );
    }

    @RequiresRole(Role.CUSTOMER)
    public Cart addItem(
            CurrentUser actor,
            AddItemRequest request
    ) {

        return locks.customer(actor.userId(), () -> {

            ensureNoPendingOrder(actor.userId());

            return writer.addItem(
                    actor.userId(), request
            );
        });
    }

    @RequiresRole(Role.CUSTOMER)
    public Cart changeQuantity(
            CurrentUser actor,
            Long menuItemId,
            int quantity
    ) {

        return locks.customer(actor.userId(), () -> {

            ensureNoPendingOrder(actor.userId());

            return writer.changeQuantity(
                    actor.userId(),
                    menuItemId,
                    quantity
            );
        });
    }

    @RequiresRole(Role.CUSTOMER)
    public Cart removeItem(
            CurrentUser actor,
            Long menuItemId
    ) {

        return locks.customer(actor.userId(), () -> {

            ensureNoPendingOrder(actor.userId());

            return writer.removeItem(
                    actor.userId(), menuItemId
            );
        });
    }

    /** The price of the cart as it is now; nothing is ordered or charged. */
    @RequiresRole(Role.CUSTOMER)
    public CartQuote quoteCart(CurrentUser actor, String couponCode) {

        Cart cart = getCart(actor);

        requireItems(cart);

        Order priced = priceCart(actor, cart, couponCode);

        return new CartQuote(
                priced.restaurantId,
                priced.items.stream()
                        .map(item -> new CartQuoteLine(
                                item.menuItemId,
                                item.itemName,
                                item.quantity,
                                item.unitPrice
                        ))
                        .toList(),
                priced.subtotal,
                priced.discount,
                priced.deliveryFee,
                priced.total,
                priced.pricingMessage
        );
    }

    /** Validates the items (FR-13) and calculates the total (FR-15). The order is not saved. */
    public Order priceCart(
            CurrentUser actor,
            Cart cart,
            String couponCode
    ) {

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
        order.couponCode = couponCode;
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
                                couponCode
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

        return order;
    }

    public void requireItems(Cart cart) {

        if (cart.items.isEmpty()) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Cart is empty"
            );
        }
    }

    public void ensureNoPendingOrder(Long customerId) {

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
}
