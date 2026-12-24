package com.example.order_service.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDateTime;

/**
 * Something another service must be told about an order. It is saved together with the status change, so it is not
 * lost when this service stops, and deleted once the other service has confirmed it.
 */
@Entity
@Table(name = "outgoing_messages")
public class OutgoingMessage {

    public enum Type {
        REFUND,
        DELIVERY,
        NOTIFICATION
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    @Column(nullable = false)
    public Long orderId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    public Type type;

    // the status to notify; the order may have moved on since
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    public OrderStatus status;

    @Column(nullable = false)
    public int attempts;

    @Column(nullable = false)
    public LocalDateTime nextAttempt;

    // true = given up: rejected by the other service, or the last attempt was unsuccessful
    @Column(nullable = false)
    public boolean failed;

    @Column(length = 500)
    public String lastError;

    @Column(nullable = false)
    public LocalDateTime createdAt;

    public OutgoingMessage() {
    }

    public OutgoingMessage(Long orderId, Type type, OrderStatus status) {
        this.orderId = orderId;
        this.type = type;
        this.status = status;
        this.createdAt = LocalDateTime.now();
        // It is sent right after the commit. The scheduled run takes over if this service stops before that.
        this.nextAttempt = createdAt.plusMinutes(1);
    }
}
