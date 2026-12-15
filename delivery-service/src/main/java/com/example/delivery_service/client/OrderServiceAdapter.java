package com.example.delivery_service.client;

import com.example.campusdashcommon.Retry;
import com.example.delivery_service.model.OrderStatus;
import com.example.delivery_service.security.Role;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * The only caller of order-service. It is a separate bean so that {@link Retry} is applied (a call from inside
 * the same class would bypass the aspect). With {@code campusdash.mock=true} (same switch as order-service) the
 * call is skipped, so this service can run before order-service is available.
 */
@Component
public class OrderServiceAdapter {

    private static final Logger log = LoggerFactory.getLogger(OrderServiceAdapter.class);

    private final OrderServiceClient client;
    private final boolean mock;

    public OrderServiceAdapter(OrderServiceClient client, @Value("${campusdash.mock:false}") boolean mock) {
        this.client = client;
        this.mock = mock;
    }

    /** Reports a courier's change of an order to OUT_FOR_DELIVERY or DELIVERED. */
    @Retry
    public void updateOrderStatus(Long orderId, OrderStatus status, Long courierId) {
        if (mock) {
            log.info("Mock mode: order {} -> {} by courier {} not sent to order-service", orderId, status, courierId);
            return;
        }
        client.updateStatus(orderId, courierId, Role.COURIER.name(), new OrderServiceClient.StatusRequest(status, null));
    }
}
