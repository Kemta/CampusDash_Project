-- Couriers are told about new delivery requests, notifications can be marked as read, and admin actions are audited.
ALTER TABLE notifications DROP CONSTRAINT ck_notifications_recipient_type;
ALTER TABLE notifications ADD CONSTRAINT ck_notifications_recipient_type
    CHECK (recipient_type IN ('USER', 'RESTAURANT', 'COURIERS'));

-- Per user, because all staff of a restaurant (and all couriers) see the same notification.
CREATE TABLE notification_reads (
    id               BIGINT IDENTITY(1,1) NOT NULL,
    notification_id  BIGINT NOT NULL,
    user_id          BIGINT NOT NULL,
    read_at          DATETIME2(6) NOT NULL,
    CONSTRAINT pk_notification_reads PRIMARY KEY (id),
    CONSTRAINT uq_notification_reads UNIQUE (notification_id, user_id),
    CONSTRAINT fk_notification_reads FOREIGN KEY (notification_id) REFERENCES notifications (id) ON DELETE CASCADE
);

-- AuditRecord in campusdash-common
CREATE TABLE action_audit_logs (
    id           BIGINT IDENTITY(1,1) NOT NULL,
    actor_id     BIGINT        NOT NULL,
    actor_role   VARCHAR(30)   NOT NULL,
    action       VARCHAR(60)   NOT NULL,
    target_type  VARCHAR(40)   NOT NULL,
    target_id    VARCHAR(60) NULL,
    old_value    VARCHAR(1000) NULL,
    new_value    VARCHAR(1000) NULL,
    occurred_at  DATETIME2(6) NOT NULL,
    CONSTRAINT pk_action_audit_logs PRIMARY KEY (id)
);

-- The order's unique reference from order-service. Order numbers alone could repeat if order-service's database is
-- replaced, so one delivery per order and one notification per change and recipient are guaranteed by the reference.
-- Rows from before this version get a reference made from their order number.
ALTER TABLE deliveries ADD order_reference VARCHAR(36);
ALTER TABLE notifications ADD order_reference VARCHAR(36);
GO
UPDATE deliveries SET order_reference = CONCAT('order-', order_id);
UPDATE notifications SET order_reference = CONCAT('order-', order_id);
ALTER TABLE deliveries ALTER COLUMN order_reference VARCHAR(36) NOT NULL;
ALTER TABLE notifications ALTER COLUMN order_reference VARCHAR(36) NOT NULL;
GO
ALTER TABLE deliveries DROP CONSTRAINT uq_deliveries_order;
ALTER TABLE deliveries ADD CONSTRAINT uq_deliveries_order_reference UNIQUE (order_reference);
ALTER TABLE notifications ADD CONSTRAINT uq_notifications_change
    UNIQUE (order_reference, order_status, recipient_type, recipient_id);
