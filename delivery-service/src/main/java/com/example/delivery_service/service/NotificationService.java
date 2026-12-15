package com.example.delivery_service.service;

import com.example.delivery_service.dto.Contracts.NotificationResponse;
import com.example.delivery_service.dto.Contracts.OrderNotice;
import com.example.delivery_service.model.Notification;
import com.example.delivery_service.model.OrderStatus;
import com.example.delivery_service.model.RecipientType;
import com.example.delivery_service.repository.DeliveryRepository;
import com.example.delivery_service.repository.NotificationRepository;
import com.example.delivery_service.security.Actor;
import com.example.delivery_service.security.Role;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/** Notifications to the customer, the restaurant and the courier at every order status change (FR-28, FR-30, UC-17). */
@Service
public class NotificationService {

    private final NotificationRepository notifications;
    private final DeliveryRepository deliveries;
    private final Clock clock;

    public NotificationService(NotificationRepository notifications, DeliveryRepository deliveries, Clock clock) {
        this.notifications = notifications;
        this.deliveries = deliveries;
        this.clock = clock;
    }

    /**
     * Notifies the customer, the restaurant and, when known, the courier. The same status change can be reported by
     * order-service and by this service's own courier actions; it is notified only once.
     *
     * @return the notifications created (empty if this change was already notified)
     */
    @Transactional
    public List<NotificationResponse> notifyOrderStatus(OrderNotice notice) {
        if (notifications.existsByOrderIdAndOrderStatus(notice.orderId(), notice.status())) {
            return List.of();
        }
        String place = deliveries.findByOrderId(notice.orderId())
                .map(delivery -> delivery.getLocation().getName())
                .orElse(null);
        String text = message(notice.orderId(), notice.status(), place);
        LocalDateTime now = LocalDateTime.now(clock);

        List<Notification> created = new ArrayList<>();
        created.add(new Notification(RecipientType.USER, notice.customerId(), notice.orderId(), notice.status(), text, now));
        created.add(new Notification(RecipientType.RESTAURANT, notice.restaurantId(), notice.orderId(), notice.status(),
                text, now));
        if (notice.courierId() != null && !notice.courierId().equals(notice.customerId())) {
            created.add(new Notification(RecipientType.USER, notice.courierId(), notice.orderId(), notice.status(),
                    text, now));
        }
        return notifications.saveAll(created).stream().map(NotificationResponse::from).toList();
    }

    /** The caller's notifications, newest first (FR-30). */
    @Transactional(readOnly = true)
    public List<NotificationResponse> listFor(Actor actor) {
        Long restaurantId = actor.role() == Role.RESTAURANT_STAFF ? actor.restaurantId() : null;
        return notifications.findVisibleTo(actor.userId(), restaurantId).stream()
                .map(NotificationResponse::from).toList();
    }

    static String message(Long orderId, OrderStatus status, String place) {
        String to = place == null ? "" : " to " + place;
        String order = "Order #" + orderId;
        return switch (status) {
            case PENDING_PAYMENT -> order + " is waiting for payment.";
            case PLACED -> order + " has been placed.";
            case ACCEPTED -> order + " was accepted by the restaurant.";
            case PREPARING -> order + " is being prepared.";
            case READY -> order + " is ready and waiting for a courier.";
            case OUT_FOR_DELIVERY -> order + " is on the way" + to + ".";
            case DELIVERED -> order + " has been delivered" + to + ".";
            case REJECTED -> order + " was rejected by the restaurant.";
            case CANCELLED -> order + " was cancelled.";
        };
    }
}
