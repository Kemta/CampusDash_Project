package com.example.delivery_service.service;

import com.example.delivery_service.model.CampusLocation;
import java.util.concurrent.atomic.AtomicBoolean;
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
import org.springframework.dao.DataIntegrityViolationException;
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

    /**
     * Creates the delivery request of a READY order (FR-25) and tells the couriers. Repeating the request returns the
     * existing one, also when two instances receive it at the same moment: the order's reference is unique in the
     * database. The location may have been deactivated since the order was placed: the food is ready, so it is
     * still delivered.
     */
    public DeliveryResponse create(CreateDeliveryRequest request) {
        try {
            return transaction.execute(status -> findOrCreate(request));
        } catch (DataIntegrityViolationException createdMeanwhile) {
            return getByOrder(request.orderId(), request.orderReference());
        }
    }

    private DeliveryResponse findOrCreate(CreateDeliveryRequest request) {
        return DeliveryResponse.from(deliveries.findByOrderReference(request.orderReference()).orElseGet(() -> {
            CampusLocation location = locations.require(request.locationId());
            Delivery created = deliveries.save(new Delivery(request.orderId(), request.orderReference(),
                    request.customerId(), request.restaurantId(), location, request.scheduledTime(),
                    LocalDateTime.now(clock)));
            notifications.notifyCouriers(request.orderId(), request.orderReference(), location.getName());
            return created;
        }));
    }

    /** Delivery requests waiting for a courier, oldest first (FR-26). */
    @Transactional(readOnly = true)
    public List<DeliveryResponse> listAvailable() {
        return deliveries.findByStatusOrderByCreatedAtAscIdAsc(DeliveryStatus.PENDING).stream()
                .map(DeliveryResponse::from).toList();
    }

    /** Deliveries the courier has accepted and not delivered yet, oldest first (FR-28). */
    @Transactional(readOnly = true)
    public List<DeliveryResponse> listAcceptedBy(Long courierId) {
        return deliveries.findByCourierIdAndStatusOrderByAssignedAtAscIdAsc(courierId, DeliveryStatus.ASSIGNED).stream()
                .map(DeliveryResponse::from).toList();
    }

    /** Used by order-service to check which courier an order's delivery is assigned to. */
    @Transactional(readOnly = true)
    public DeliveryResponse getByOrder(Long orderId, String orderReference) {
        return deliveries.findByOrderReference(orderReference)
                .filter(delivery -> delivery.getOrderId().equals(orderId)).map(DeliveryResponse::from)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "DELIVERY_NOT_FOUND",
                        "No delivery exists for order " + orderId + "."));
    }

    /**
     * A courier accepts a request (FR-27, UC-12): only one courier can get it; the order goes OUT_FOR_DELIVERY. The
     * same courier may repeat the call, e.g. after a timeout.
     */
    public DeliveryResponse accept(Long deliveryId, Long courierId) {
        Delivery assigned;
        AtomicBoolean newlyAssigned = new AtomicBoolean();
        try {
            assigned = transaction.execute(status -> {
                Delivery delivery = require(deliveryId);
                if (!delivery.isAssignedTo(courierId)) {
                    delivery.assignCourier(courierId, LocalDateTime.now(clock));
                    deliveries.flush(); // the version check runs here, so a concurrent accept fails now
                    newlyAssigned.set(true);
                }
                return delivery;
            });
        } catch (OptimisticLockingFailureException anotherCourierWasFaster) {
            throw Delivery.alreadyAssigned(deliveryId);
        }

        try {
            orderService.updateOrderStatus(assigned.getOrderId(), OrderStatus.OUT_FOR_DELIVERY, courierId);
        } catch (RuntimeException orderServiceFailure) {
            // After a timeout order-service may have done the update: then the courier keeps the delivery.
            if (!orderService.isOutForDelivery(assigned.getOrderId(), courierId)) {
                if (newlyAssigned.get()) {
                    release(deliveryId, orderServiceFailure);
                }
                throw orderServiceFailure;
            }
        }
        notify(assigned, OrderStatus.OUT_FOR_DELIVERY);
        log.info("Delivery {} (order {}) accepted by courier {}", deliveryId, assigned.getOrderId(), courierId);
        return DeliveryResponse.from(assigned);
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

        Delivery delivered = transaction.execute(status -> {
            Delivery delivery = require(deliveryId);
            delivery.markDelivered(courierId, now);
            return delivery;
        });
        notify(delivered, OrderStatus.DELIVERED);
        log.info("Delivery {} (order {}) delivered by courier {}", deliveryId, delivered.getOrderId(), courierId);
        return DeliveryResponse.from(delivered);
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
    private void notify(Delivery delivery, OrderStatus status) {
        notifications.notifyOrderStatus(new OrderNotice(delivery.getOrderId(), delivery.getOrderReference(),
                delivery.getCustomerId(), delivery.getRestaurantId(), delivery.getCourierId(), status));
    }

    private Delivery require(Long deliveryId) {
        return deliveries.findWithLocationById(deliveryId).orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND,
                "DELIVERY_NOT_FOUND", "Delivery " + deliveryId + " was not found."));
    }
}
