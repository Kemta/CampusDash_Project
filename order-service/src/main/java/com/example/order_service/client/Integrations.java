package com.example.order_service.client;

import com.example.campusdashcommon.Retry;
import com.example.order_service.dto.Contracts.*;
import com.example.order_service.model.Order;
import com.example.order_service.model.OrderStatus;
import feign.FeignException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Component
public class Integrations {

    private static final Logger log =
            LoggerFactory.getLogger(Integrations.class);

    private final RemoteClients.RestaurantClient restaurant;
    private final RemoteClients.PaymentClient payment;
    private final RemoteClients.DeliveryClient delivery;

    @Value("${campusdash.mock}")
    private boolean mock;

    // Delivery & Notification Service can be used for real while
    // the other services are still mocked (defaults to campusdash.mock).
    @Value("${campusdash.mock.delivery:${campusdash.mock}}")
    private boolean mockDelivery;

    private record Product(String name, BigDecimal price) {
    }

    private static final Map<Long, Product> MENU = Map.of(
            101L, new Product(
                    "Chicken Sandwich",
                    new BigDecimal("60.00")
            ),
            102L, new Product(
                    "French Fries",
                    new BigDecimal("25.00")
            ),
            103L, new Product(
                    "Orange Juice",
                    new BigDecimal("20.00")
            )
    );

    public Integrations(
            RemoteClients.RestaurantClient restaurant,
            RemoteClients.PaymentClient payment,
            RemoteClients.DeliveryClient delivery
    ) {
        this.restaurant = restaurant;
        this.payment = payment;
        this.delivery = delivery;
    }

    @Retry
    public MenuValidationResponse validateItems(
            MenuValidationRequest request
    ) {

        if (!mock) {
            return restaurant.validateItems(request);
        }

        if (request.restaurantId() != 1L) {
            return new MenuValidationResponse(
                    false, List.of(),
                    "Restaurant is closed or unavailable"
            );
        }

        List<MenuPrice> result = new ArrayList<>();

        for (ItemQuantity item : request.items()) {

            Product product = MENU.get(item.menuItemId());

            if (product == null) {
                return new MenuValidationResponse(
                        false, List.of(),
                        "Menu item is unavailable: "
                                + item.menuItemId()
                );
            }

            result.add(new MenuPrice(
                    item.menuItemId(),
                    product.name(),
                    product.price()
            ));
        }

        return new MenuValidationResponse(
                true, result, "Items are available"
        );
    }

    @Retry
    public QuoteResponse calculateQuote(
            QuoteRequest request
    ) {

        if (!mock) {
            return payment.calculateQuote(request);
        }

        BigDecimal subtotal = request.subtotal();
        BigDecimal discount = BigDecimal.ZERO;
        String message = "Standard price";

        // The mock does not know who is a student.
        if ("CAMPUS10".equalsIgnoreCase(request.couponCode())) {

            discount = discount.add(
                    subtotal.multiply(
                            new BigDecimal("0.10")
                    )
            );

            message += "; coupon applied";

        } else if (request.couponCode() != null
                && !request.couponCode().isBlank()) {

            message += "; invalid coupon ignored";
        }

        discount = discount.setScale(
                2, RoundingMode.HALF_UP
        );

        BigDecimal deliveryFee = new BigDecimal("10.00");

        BigDecimal total = subtotal
                .subtract(discount)
                .add(deliveryFee);

        return new QuoteResponse(
                discount, deliveryFee, total, message
        );
    }

    // A declined payment is tried again too (UC-04, alternative 4a). This is safe:
    // payment-service charges an order only once.
    @Retry(whenResult = "#result?.status() == 'FAILED'")
    public PaymentResponse processPayment(
            PaymentRequest request
    ) {

        if (!mock) {
            return payment.processPayment(request);
        }

        // Like payment-service's default limit
        if (request.amount().compareTo(new BigDecimal("5000.00")) > 0) {
            return new PaymentResponse("FAILED", null);
        }

        return new PaymentResponse(
                "PAID",
                "MOCK-PAY-" + request.orderReference()
        );
    }

    @Retry
    public RefundResponse refund(Order order) {

        if (!mock) {
            return payment.refund(order.id, order.reference);
        }

        log.info("Mock refund for order {}", order.id);

        return new RefundResponse("REFUNDED");
    }

    @Retry
    public LocationResponse getLocation(Long id) {

        if (!mockDelivery) {
            try {
                return delivery.getLocation(id);
            } catch (FeignException.NotFound unknownLocation) {
                // placeOrder answers 400 "Invalid campus delivery location"
                return null;
            }
        }

        return new LocationResponse(
                id,
                id >= 1 && id <= 3
        );
    }

    @Retry
    public void createDelivery(Order order) {

        if (mockDelivery) {
            log.info(
                    "Mock delivery created for order {}",
                    order.id
            );
            return;
        }

        delivery.createDelivery(new DeliveryRequest(
                order.id,
                order.reference,
                order.customerId,
                order.restaurantId,
                order.locationId,
                order.scheduledTime
        ));
    }

    @Retry
    public DeliveryAssignment getAssignment(Order order) {

        if (!mockDelivery) {
            try {
                return delivery.getAssignment(
                        order.id, order.reference
                );
            } catch (FeignException.NotFound noDelivery) {
                // updateStatus answers 403 "Delivery is not assigned to this courier"
                return null;
            }
        }

        // Mock courier ID
        return new DeliveryAssignment(order.id, 3L);
    }

    @Retry
    public void notifyStatus(
            Order order,
            OrderStatus status
    ) {

        if (mockDelivery) {
            log.info(
                    "Mock notification: order {}, status {}",
                    order.id,
                    status
            );
            return;
        }

        delivery.sendNotification(new OrderNotice(
                order.id,
                order.reference,
                order.customerId,
                order.restaurantId,
                order.courierId,
                status
        ));
    }
}
