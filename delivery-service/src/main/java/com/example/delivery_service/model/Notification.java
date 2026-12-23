package com.example.delivery_service.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.LocalDateTime;

/**
 * A message about an order status change for a user or a restaurant (class diagram: Notification; FR-28, FR-30).
 * {@code orderReference} + {@code orderStatus} identify the change. They are unique per recipient in the database, so
 * the same change is never notified twice, even when two instances receive it at the same moment.
 */
@Entity
@Table(name = "notifications")
public class Notification {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "recipient_type", nullable = false, length = 20)
    private RecipientType recipientType;

    @Column(name = "recipient_id", nullable = false)
    private Long recipientId;

    @Column(name = "order_id", nullable = false)
    private Long orderId;

    @Column(name = "order_reference", nullable = false, length = 36)
    private String orderReference;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "order_status", nullable = false, length = 30)
    private OrderStatus orderStatus;

    @Column(nullable = false, length = 500)
    private String message;

    @Column(name = "sent_at", nullable = false)
    private LocalDateTime sentAt;

    protected Notification() {
    }

    public Notification(RecipientType recipientType, Long recipientId, Long orderId, String orderReference,
                        OrderStatus orderStatus, String message, LocalDateTime sentAt) {
        this.recipientType = recipientType;
        this.recipientId = recipientId;
        this.orderId = orderId;
        this.orderReference = orderReference;
        this.orderStatus = orderStatus;
        this.message = message;
        this.sentAt = sentAt;
    }

    public Long getId() {
        return id;
    }

    public RecipientType getRecipientType() {
        return recipientType;
    }

    public Long getRecipientId() {
        return recipientId;
    }

    public Long getOrderId() {
        return orderId;
    }

    public OrderStatus getOrderStatus() {
        return orderStatus;
    }

    public String getMessage() {
        return message;
    }

    public LocalDateTime getSentAt() {
        return sentAt;
    }
}
