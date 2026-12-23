package com.example.campusdashcommon;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDateTime;

/** One audited action (NFR-07): who, when, what, and the old and new value. Each service has its own table. */
@Entity
@Table(name = "action_audit_logs")
public class AuditRecord {

    static final int MAX_VALUE_LENGTH = 1000;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "actor_id", nullable = false)
    private Long actorId;

    @Column(name = "actor_role", nullable = false, length = 30)
    private String actorRole;

    @Column(nullable = false, length = 60)
    private String action;

    @Column(name = "target_type", nullable = false, length = 40)
    private String targetType;

    @Column(name = "target_id", length = 60)
    private String targetId;

    @Column(name = "old_value", length = MAX_VALUE_LENGTH)
    private String oldValue;

    @Column(name = "new_value", length = MAX_VALUE_LENGTH)
    private String newValue;

    @Column(name = "occurred_at", nullable = false)
    private LocalDateTime occurredAt;

    protected AuditRecord() {
    }

    public AuditRecord(CurrentUser actor, String action, String targetType, String targetId, String oldValue,
                       String newValue) {
        this.actorId = actor.userId();
        this.actorRole = actor.role().name();
        this.action = action;
        this.targetType = targetType;
        this.targetId = targetId;
        this.oldValue = shorten(oldValue);
        this.newValue = shorten(newValue);
        this.occurredAt = LocalDateTime.now();
    }

    private static String shorten(String value) {
        return value == null || value.length() <= MAX_VALUE_LENGTH ? value : value.substring(0, MAX_VALUE_LENGTH);
    }

    public Long getId() {
        return id;
    }

    public Long getActorId() {
        return actorId;
    }

    public String getActorRole() {
        return actorRole;
    }

    public String getAction() {
        return action;
    }

    public String getTargetType() {
        return targetType;
    }

    public String getTargetId() {
        return targetId;
    }

    public String getOldValue() {
        return oldValue;
    }

    public String getNewValue() {
        return newValue;
    }

    public LocalDateTime getOccurredAt() {
        return occurredAt;
    }
}
