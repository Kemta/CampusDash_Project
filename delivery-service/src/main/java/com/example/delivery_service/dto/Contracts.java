package com.example.delivery_service.dto;

import com.example.delivery_service.model.CampusLocation;
import com.example.delivery_service.model.Delivery;
import com.example.delivery_service.model.DeliveryStatus;
import com.example.delivery_service.model.LocationType;
import com.example.delivery_service.model.Notification;
import com.example.delivery_service.model.OrderStatus;
import com.example.delivery_service.model.RecipientType;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.time.LocalDateTime;

/**
 * Request and response bodies (same style as order-service's {@code Contracts}). {@link CreateDeliveryRequest},
 * {@link OrderNotice}, {@link DeliveryResponse} and {@link LocationResponse} use the field names order-service
 * already sends and reads.
 */
public final class Contracts {

    private Contracts() {
    }

    /** Sent by order-service when an order becomes READY (FR-25). {@code orderReference} is never used twice. */
    public record CreateDeliveryRequest(
            @NotNull @Positive Long orderId,
            @NotBlank @Size(max = 36) String orderReference,
            @NotNull @Positive Long customerId,
            @NotNull @Positive Long restaurantId,
            @NotNull @Positive Long locationId,
            LocalDateTime scheduledTime) {
    }

    /** The courier's status update (FR-28); only DELIVERED is accepted, OUT_FOR_DELIVERY is set on accept. */
    public record DeliveryStatusUpdateRequest(@NotNull DeliveryStatus status) {
    }

    /** order-service reads {@code orderId} and {@code courierId} from it. */
    public record DeliveryResponse(
            Long id,
            Long orderId,
            Long customerId,
            Long restaurantId,
            LocationResponse location,
            Long courierId,
            DeliveryStatus status,
            LocalDateTime scheduledTime,
            LocalDateTime createdAt,
            LocalDateTime assignedAt,
            LocalDateTime deliveredAt) {

        public static DeliveryResponse from(Delivery d) {
            return new DeliveryResponse(d.getId(), d.getOrderId(), d.getCustomerId(), d.getRestaurantId(),
                    LocationResponse.from(d.getLocation()), d.getCourierId(), d.getStatus(), d.getScheduledTime(),
                    d.getCreatedAt(), d.getAssignedAt(), d.getDeliveredAt());
        }
    }

    /** {@code active} may be omitted and then means true; false takes the location out of use. */
    public record LocationRequest(
            @NotBlank @Size(max = 100) String name,
            @NotNull LocationType type,
            Boolean active) {
    }

    /** order-service reads {@code id} and {@code active} from it. */
    public record LocationResponse(Long id, String name, LocationType type, boolean active) {

        public static LocationResponse from(CampusLocation l) {
            return new LocationResponse(l.getId(), l.getName(), l.getType(), l.isActive());
        }
    }

    /** Sent by order-service on every order status change (FR-28, UC-17). */
    public record OrderNotice(
            @NotNull @Positive Long orderId,
            @NotBlank @Size(max = 36) String orderReference,
            @NotNull @Positive Long customerId,
            @NotNull @Positive Long restaurantId,
            @Positive Long courierId,
            @NotNull OrderStatus status) {
    }

    public record NotificationResponse(
            Long id,
            RecipientType recipientType,
            Long recipientId,
            Long orderId,
            OrderStatus orderStatus,
            String message,
            LocalDateTime sentAt,
            boolean read) {

        public static NotificationResponse from(Notification n, boolean read) {
            return new NotificationResponse(n.getId(), n.getRecipientType(), n.getRecipientId(), n.getOrderId(),
                    n.getOrderStatus(), n.getMessage(), n.getSentAt(), read);
        }
    }
}
