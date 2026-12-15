package com.example.delivery_service.model;

/**
 * Delivery lifecycle (sequence diagram 8.3): PENDING (created for a READY order, FR-25) -> ASSIGNED (accepted by one
 * courier, order OUT_FOR_DELIVERY, FR-27) -> DELIVERED (FR-28).
 */
public enum DeliveryStatus {
    PENDING,
    ASSIGNED,
    DELIVERED
}
