package com.example.delivery_service.model;

/**
 * Who a notification is for: USER (a customer or courier; recipientId = user id) or RESTAURANT (the staff of a
 * restaurant; recipientId = restaurant id, shown to RESTAURANT_STAFF with that X-Restaurant-Id).
 */
public enum RecipientType {
    USER,
    RESTAURANT,
    /** Every courier: a new delivery request is waiting (sequence diagram 8.3, step 3); recipientId is 0. */
    COURIERS
}
