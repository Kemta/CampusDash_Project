package com.example.order_service.client;

import com.example.order_service.dto.Contracts.*;
import com.example.order_service.model.Order;
import com.example.order_service.model.OrderStatus;
import feign.FeignException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

@Component
public class Integrations {

    private static final Logger log =
            LoggerFactory.getLogger(Integrations.class);

    private final RemoteClients.RestaurantClient restaurant;
    private final RemoteClients.PaymentClient payment;
    private final RemoteClients.DeliveryClient delivery;

    @Value("${campusdash.mock}")
    private boolean mock;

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

    public MenuValidationResponse validateItems(
            MenuValidationRequest request
    ) {

        if (!mock) {
            return remote(() ->
                    restaurant.validateItems(request));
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

    public QuoteResponse calculateQuote(
            QuoteRequest request
    ) {

        if (!mock) {
            return remote(() ->
                    payment.calculateQuote(request));
        }

        BigDecimal subtotal = request.subtotal();
        BigDecimal discount = BigDecimal.ZERO;
        String message = "Standard price";

        // Mock student discount: customer 1 is a student
        if (request.customerId() == 1L) {
            discount = subtotal.multiply(
                    new BigDecimal("0.10")
            );
            message = "Student discount applied";
        }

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

    public PaymentResponse processPayment(
            PaymentRequest request
    ) {

        if (!mock) {
            return remote(() ->
                    payment.processPayment(request));
        }

        // Customer 99 is used to test payment failure
        if (request.customerId() == 99L) {
            return new PaymentResponse("FAILED", null);
        }

        return new PaymentResponse(
                "PAID",
                "MOCK-PAY-" + request.orderId()
        );
    }

    public RefundResponse refund(Long orderId) {

        if (!mock) {
            return remote(() -> payment.refund(orderId));
        }

        log.info("Mock refund for order {}", orderId);

        return new RefundResponse("REFUNDED");
    }

    public LocationResponse getLocation(Long id) {

        if (!mock) {
            return remote(() -> delivery.getLocation(id));
        }

        return new LocationResponse(
                id,
                id >= 1 && id <= 3
        );
    }

    public void createDelivery(Order order) {

        if (mock) {
            log.info(
                    "Mock delivery created for order {}",
                    order.id
            );
            return;
        }

        remote(() -> {
            delivery.createDelivery(new DeliveryRequest(
                    order.id,
                    order.customerId,
                    order.restaurantId,
                    order.locationId,
                    order.scheduledTime
            ));
            return null;
        });
    }

    public DeliveryAssignment getAssignment(Long orderId) {

        if (!mock) {
            return remote(() ->
                    delivery.getAssignment(orderId));
        }

        // Mock courier ID
        return new DeliveryAssignment(orderId, 3L);
    }

    public void notifyStatus(Order order) {

        if (mock) {
            log.info(
                    "Mock notification: order {}, status {}",
                    order.id,
                    order.status
            );
            return;
        }

        remote(() -> {
            delivery.sendNotification(new OrderNotice(
                    order.id,
                    order.customerId,
                    order.restaurantId,
                    order.courierId,
                    order.status
            ));
            return null;
        });
    }

    private <T> T remote(Supplier<T> call) {

        try {
            return call.get();

        } catch (FeignException exception) {

            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "A collaborating CampusDash service "
                            + "is unavailable",
                    exception
            );
        }
    }
}
