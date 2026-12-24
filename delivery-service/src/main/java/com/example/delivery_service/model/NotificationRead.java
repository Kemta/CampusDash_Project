package com.example.delivery_service.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDateTime;

/**
 * A user has read a notification (class diagram: Notification.read). Stored per user, because all staff of a
 * restaurant and all couriers share one notification.
 */
@Entity
@Table(name = "notification_reads")
public class NotificationRead {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "notification_id", nullable = false)
    private Long notificationId;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "read_at", nullable = false)
    private LocalDateTime readAt;

    protected NotificationRead() {
    }

    public NotificationRead(Long notificationId, Long userId, LocalDateTime readAt) {
        this.notificationId = notificationId;
        this.userId = userId;
        this.readAt = readAt;
    }

    public Long getNotificationId() {
        return notificationId;
    }
}
