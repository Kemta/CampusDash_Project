package com.example.delivery_service.model;

/**
 * Order statuses as defined by order-service (Member 1). Received in order-status notices and sent back when
 * a courier changes the status. Kept as a local copy: services share contracts, not classes.
 */
public enum OrderStatus {
    PENDING_PAYMENT,
    PLACED,
    ACCEPTED,
    PREPARING,
    READY,
    OUT_FOR_DELIVERY,
    DELIVERED,
    REJECTED,
    CANCELLED
}
