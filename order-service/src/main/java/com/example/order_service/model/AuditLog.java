package com.example.order_service.model;

import jakarta.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "audit_logs")
public class AuditLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    public Long orderId;

    public Long actorId;

    public String action;

    public String oldValue;

    public String newValue;

    public LocalDateTime timestamp;

    public AuditLog() {
    }

    public AuditLog(
            Long orderId,
            Long actorId,
            String action,
            String oldValue,
            String newValue
    ) {
        this.orderId = orderId;
        this.actorId = actorId;
        this.action = action;
        this.oldValue = oldValue;
        this.newValue = newValue;
        this.timestamp = LocalDateTime.now();
    }
}
