package com.example.delivery_service.model;

import com.example.campusdashcommon.ApiException;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.springframework.http.HttpStatus;

import java.time.LocalDateTime;

/**
 * The delivery request of one order (class diagram: Delivery). {@link #version} gives optimistic locking: when two
 * couriers accept the same request at the same time only the first update succeeds (UC-12, alternative 2a).
 */
@Entity
@Table(name = "deliveries")
public class Delivery {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "order_id", nullable = false)
    private Long orderId;

    /** order-service's unique reference of the order: one delivery per order. */
    @Column(name = "order_reference", nullable = false, unique = true, length = 36)
    private String orderReference;

    @Column(name = "customer_id", nullable = false)
    private Long customerId;

    @Column(name = "restaurant_id", nullable = false)
    private Long restaurantId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "location_id", nullable = false)
    private CampusLocation location;

    @Column(name = "courier_id")
    private Long courierId;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 20)
    private DeliveryStatus status;

    /** Optional delivery time chosen by the customer. */
    @Column(name = "scheduled_time")
    private LocalDateTime scheduledTime;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "assigned_at")
    private LocalDateTime assignedAt;

    @Column(name = "delivered_at")
    private LocalDateTime deliveredAt;

    @Version
    @Column(nullable = false)
    private Long version;

    protected Delivery() {
    }

    public Delivery(Long orderId, String orderReference, Long customerId, Long restaurantId,
                    CampusLocation location, LocalDateTime scheduledTime, LocalDateTime now) {
        this.orderId = orderId;
        this.orderReference = orderReference;
        this.customerId = customerId;
        this.restaurantId = restaurantId;
        this.location = location;
        this.scheduledTime = scheduledTime;
        this.status = DeliveryStatus.PENDING;
        this.createdAt = now;
    }

    /** PENDING -> ASSIGNED. */
    public void assignCourier(Long courierId, LocalDateTime now) {
        if (status != DeliveryStatus.PENDING) {
            throw alreadyAssigned(id);
        }
        this.status = DeliveryStatus.ASSIGNED;
        this.courierId = courierId;
        this.assignedAt = now;
    }

    public boolean isAssignedTo(Long candidateCourierId) {
        return status == DeliveryStatus.ASSIGNED && candidateCourierId.equals(courierId);
    }

    /** Undoes {@link #assignCourier} when order-service could not record OUT_FOR_DELIVERY. */
    public void releaseAssignment() {
        this.status = DeliveryStatus.PENDING;
        this.courierId = null;
        this.assignedAt = null;
    }

    /** ASSIGNED -> DELIVERED, by the assigned courier only. */
    public void markDelivered(Long byCourierId, LocalDateTime now) {
        if (courierId == null || !courierId.equals(byCourierId)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "NOT_ASSIGNED_COURIER",
                    "Delivery " + id + " is not assigned to you.");
        }
        if (status != DeliveryStatus.ASSIGNED) {
            throw new ApiException(HttpStatus.CONFLICT, "INVALID_DELIVERY_STATUS",
                    "Delivery " + id + " is already " + status + ".");
        }
        this.status = DeliveryStatus.DELIVERED;
        this.deliveredAt = now;
    }

    public static ApiException alreadyAssigned(Long deliveryId) {
        return new ApiException(HttpStatus.CONFLICT, "DELIVERY_ALREADY_ASSIGNED",
                "Delivery " + deliveryId + " is no longer available: another courier accepted it first.");
    }

    public Long getId() {
        return id;
    }

    public Long getOrderId() {
        return orderId;
    }

    public String getOrderReference() {
        return orderReference;
    }

    public Long getCustomerId() {
        return customerId;
    }

    public Long getRestaurantId() {
        return restaurantId;
    }

    public CampusLocation getLocation() {
        return location;
    }

    public Long getCourierId() {
        return courierId;
    }

    public DeliveryStatus getStatus() {
        return status;
    }

    public LocalDateTime getScheduledTime() {
        return scheduledTime;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public LocalDateTime getAssignedAt() {
        return assignedAt;
    }

    public LocalDateTime getDeliveredAt() {
        return deliveredAt;
    }

    public Long getVersion() {
        return version;
    }
}
