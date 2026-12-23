package com.example.delivery_service.service;

import com.example.campusdashcommon.ApiException;
import com.example.campusdashcommon.CurrentUser;
import com.example.campusdashcommon.Role;
import com.example.delivery_service.model.NotificationRead;
import com.example.delivery_service.repository.NotificationReadRepository;
import org.springframework.http.HttpStatus;
import java.util.Set;
import java.util.stream.Collectors;
import com.example.delivery_service.dto.Contracts.NotificationResponse;
import com.example.delivery_service.dto.Contracts.OrderNotice;
import com.example.delivery_service.model.Notification;
import com.example.delivery_service.model.OrderStatus;
import com.example.delivery_service.model.RecipientType;
import com.example.delivery_service.repository.DeliveryRepository;
import com.example.delivery_service.repository.NotificationRepository;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/** Notifications to the customer, the restaurant and the courier at every order status change (FR-28, FR-30, UC-17). */
@Service
public class NotificationService {

    private final NotificationRepository notifications;
    private final NotificationReadRepository reads;
    private final DeliveryRepository deliveries;
    private final Clock clock;
    private final TransactionTemplate transaction;

    public NotificationService(NotificationRepository notifications, NotificationReadRepository reads,
                               DeliveryRepository deliveries, Clock clock,
                               PlatformTransactionManager transactionManager) {
        this.notifications = notifications;
        this.reads = reads;
        this.deliveries = deliveries;
        this.clock = clock;
        this.transaction = new TransactionTemplate(transactionManager);
    }

    /**
     * Notifies the customer, the restaurant and, when known, the courier. The same status change can be reported by
     * order-service and by this service's own courier actions; it is notified only once. When two instances receive
     * it at the same moment, the unique constraint of the table lets only one of them save it.
     *
     * @return the notifications created (empty if this change was already notified)
     */
    public List<NotificationResponse> notifyOrderStatus(OrderNotice notice) {
        try {
            return transaction.execute(status -> saveOnce(notice));
        } catch (DataIntegrityViolationException notifiedMeanwhile) {
            return List.of();
        }
    }

    private List<NotificationResponse> saveOnce(OrderNotice notice) {
        if (notifications.existsByOrderReferenceAndOrderStatusAndRecipientTypeNot(notice.orderReference(),
                notice.status(), RecipientType.COURIERS)) {
            return List.of();
        }
        String place = deliveries.findByOrderReference(notice.orderReference())
                .map(delivery -> delivery.getLocation().getName())
                .orElse(null);
        String text = message(notice.orderId(), notice.status(), place);
        LocalDateTime now = LocalDateTime.now(clock);

        List<Notification> created = new ArrayList<>();
        created.add(new Notification(RecipientType.USER, notice.customerId(), notice.orderId(),
                notice.orderReference(), notice.status(), text, now));
        created.add(new Notification(RecipientType.RESTAURANT, notice.restaurantId(), notice.orderId(),
                notice.orderReference(), notice.status(), text, now));
        if (notice.courierId() != null && !notice.courierId().equals(notice.customerId())) {
            created.add(new Notification(RecipientType.USER, notice.courierId(), notice.orderId(),
                    notice.orderReference(), notice.status(), text, now));
        }
        return notifications.saveAll(created).stream()
                .map(notification -> NotificationResponse.from(notification, false)).toList();
    }

    /** Tells the couriers about a new delivery request (sequence diagram 8.3, step 3). */
    @Transactional
    public void notifyCouriers(Long orderId, String orderReference, String place) {
        notifications.save(new Notification(RecipientType.COURIERS, 0L, orderId, orderReference, OrderStatus.READY,
                "New delivery request: order #" + orderId + " to " + place + ".", LocalDateTime.now(clock)));
    }

    /** The caller's notifications, newest first (FR-30). */
    @Transactional(readOnly = true)
    public List<NotificationResponse> listFor(CurrentUser user) {
        Set<Long> read = reads.findByUserId(user.userId()).stream()
                .map(NotificationRead::getNotificationId).collect(Collectors.toSet());
        return visibleTo(user).stream()
                .map(notification -> NotificationResponse.from(notification, read.contains(notification.getId())))
                .toList();
    }

    /** Marks a notification as read for the caller only. Repeating it changes nothing. */
    @Transactional
    public NotificationResponse markRead(Long notificationId, CurrentUser user) {
        Notification notification = visibleTo(user).stream()
                .filter(candidate -> notificationId.equals(candidate.getId()))
                .findFirst()
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "NOTIFICATION_NOT_FOUND",
                        "Notification " + notificationId + " was not found."));
        if (!reads.existsByNotificationIdAndUserId(notificationId, user.userId())) {
            reads.save(new NotificationRead(notificationId, user.userId(), LocalDateTime.now(clock)));
        }
        return NotificationResponse.from(notification, true);
    }

    private List<Notification> visibleTo(CurrentUser user) {
        Long restaurantId = user.role() == Role.RESTAURANT_STAFF ? user.restaurantId() : null;
        return notifications.findVisibleTo(user.userId(), restaurantId, user.role() == Role.COURIER);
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
