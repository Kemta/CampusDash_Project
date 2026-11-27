package com.example.order_service.model;

public enum OrderStatus {

    PENDING_PAYMENT,
    PLACED,
    ACCEPTED,
    PREPARING,
    READY,
    OUT_FOR_DELIVERY,
    DELIVERED,
    REJECTED,
    CANCELLED;

    public boolean canMoveTo(OrderStatus next) {

        return switch (this) {

            case PENDING_PAYMENT ->
                    next == PLACED;

            case PLACED ->
                    next == ACCEPTED ||
                            next == REJECTED ||
                            next == CANCELLED;

            case ACCEPTED ->
                    next == PREPARING ||
                            next == CANCELLED;

            case PREPARING ->
                    next == READY;

            case READY ->
                    next == OUT_FOR_DELIVERY;

            case OUT_FOR_DELIVERY ->
                    next == DELIVERED;

            case DELIVERED, REJECTED, CANCELLED ->
                    false;
        };
    }
}
