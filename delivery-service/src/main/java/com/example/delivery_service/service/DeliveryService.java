package com.example.delivery_service.service;

import com.example.campusdashcommon.ApiException;
import com.example.delivery_service.client.OrderServiceAdapter;
import com.example.delivery_service.dto.Contracts.CreateDeliveryRequest;
import com.example.delivery_service.dto.Contracts.DeliveryResponse;
import com.example.delivery_service.dto.Contracts.OrderNotice;
import com.example.delivery_service.model.Delivery;
import com.example.delivery_service.model.DeliveryStatus;
import com.example.delivery_service.model.OrderStatus;
import com.example.delivery_service.repository.DeliveryRepository;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Delivery management (FR-25 to FR-28, UC-12, UC-13, sequence diagram 8.3).
 *
 * <p>{@link #accept} and {@link #updateStatus} use short transactions around the order-service call instead of one
 * long one: the assignment must be committed before order-service is called, because order-service checks it
 * through {@code GET /api/deliveries/order/{orderId}}. If order-service cannot be updated, the assignment is undone
 * so the request becomes available again.
 */
@Service
public class DeliveryService {

    private static final Logger log = LoggerFactory.getLogger(DeliveryService.class);

    private final DeliveryRepository deliveries;
    private final CampusLocationService locations;
    private final NotificationService notifications;
    private final OrderServiceAdapter orderService;
    private final Clock clock;
    private final TransactionTemplate transaction;

    public DeliveryService(DeliveryRepository deliveries, CampusLocationService locations,
                           NotificationService notifications, OrderServiceAdapter orderService, Clock clock,
                           PlatformTransactionManager transactionManager) {
        this.deliveries = deliveries;
        this.locations = locations;
        this.notifications = notifications;
        this.orderService = orderService;
        this.clock = clock;
        this.transaction = new TransactionTemplate(transactionManager);
    }

    /** Creates the delivery request of a READY order (FR-25). Repeating the request returns the existing one. */
    @Transactional
    public DeliveryResponse create(CreateDeliveryRequest request) {
        Delivery delivery = deliveries.findByOrderId(request.orderId()).orElseGet(() -> deliveries.save(new Delivery(
                request.orderId(), request.customerId(), request.restaurantId(),
                locations.requireActive(request.locationId()), request.scheduledTime(), LocalDateTime.now(clock))));
        return DeliveryResponse.from(delivery);
    }

    /** Delivery requests waiting for a courier, oldest first (FR-26). */
    @Transactional(readOnly = true)
    public List<DeliveryResponse> listAvailable() {
        return deliveries.findByStatusOrderByCreatedAtAscIdAsc(DeliveryStatus.PENDING).stream()
                .map(DeliveryResponse::from).toList();
    }

    /** Used by order-service to check which courier an order's delivery is assigned to. */
    @Transactional(readOnly = true)
    public DeliveryResponse getByOrder(Long orderId) {
        return deliveries.findByOrderId(orderId).map(DeliveryResponse::from)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "DELIVERY_NOT_FOUND",
                        "No delivery exists for order " + orderId + "."));
    }

    /** A courier accepts a request (FR-27, UC-12): only one courier can get it; the order goes OUT_FOR_DELIVERY. */
    public DeliveryResponse accept(Long deliveryId, Long courierId) {
        DeliveryResponse assigned;
        try {
            assigned = transaction.execute(status -> {
                Delivery delivery = require(deliveryId);
                delivery.assignCourier(courierId, LocalDateTime.now(clock));
                deliveries.flush(); // the version check runs here, so a concurrent accept fails now
                return DeliveryResponse.from(delivery);
            });
        } catch (OptimisticLockingFailureException anotherCourierWasFaster) {
            throw Delivery.alreadyAssigned(deliveryId);
        }

        try {
            orderService.updateOrderStatus(assigned.orderId(), OrderStatus.OUT_FOR_DELIVERY, courierId);
        } catch (RuntimeException orderServiceFailure) {
            release(deliveryId, orderServiceFailure);
            throw orderServiceFailure;
        }
        notify(assigned, OrderStatus.OUT_FOR_DELIVERY);
        log.info("Delivery {} (order {}) accepted by courier {}", deliveryId, assigned.orderId(), courierId);
        return assigned;
    }

    /** The assigned courier reports the delivery as delivered (FR-28, UC-13). */
    public DeliveryResponse updateStatus(Long deliveryId, DeliveryStatus requested, Long courierId) {
        if (requested != DeliveryStatus.DELIVERED) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "UNSUPPORTED_STATUS_UPDATE", "Only DELIVERED can be set "
                    + "here; a delivery becomes ASSIGNED through POST /api/deliveries/{id}/accept.");
        }
        LocalDateTime now = LocalDateTime.now(clock);
        Delivery current = require(deliveryId);
        current.markDelivered(courierId, now); // checks courier and status before order-service is told
        orderService.updateOrderStatus(current.getOrderId(), OrderStatus.DELIVERED, courierId);

        DeliveryResponse delivered = transaction.execute(status -> {
            Delivery delivery = require(deliveryId);
            delivery.markDelivered(courierId, now);
            return DeliveryResponse.from(delivery);
        });
        notify(delivered, OrderStatus.DELIVERED);
        log.info("Delivery {} (order {}) delivered by courier {}", deliveryId, delivered.orderId(), courierId);
        return delivered;
    }

    private void release(Long deliveryId, RuntimeException cause) {
        try {
            transaction.executeWithoutResult(status -> require(deliveryId).releaseAssignment());
            log.warn("order-service not updated; delivery {} is available again: {}", deliveryId, cause.toString());
        } catch (RuntimeException releaseFailure) {
            cause.addSuppressed(releaseFailure);
            log.error("Could not release delivery {} after the order-service failure", deliveryId, releaseFailure);
        }
    }

    /** Customer, restaurant and courier are notified at every delivery step (FR-28, sequence diagram 8.3). */
    private void notify(DeliveryResponse delivery, OrderStatus status) {
        notifications.notifyOrderStatus(new OrderNotice(delivery.orderId(), delivery.customerId(),
                delivery.restaurantId(), delivery.courierId(), status));
    }

    private Delivery require(Long deliveryId) {
        return deliveries.findWithLocationById(deliveryId).orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND,
                "DELIVERY_NOT_FOUND", "Delivery " + deliveryId + " was not found."));
    }
}
