-- CampusDash Delivery & Notification Service - schema for Microsoft SQL Server (2019 or later).
-- Owned exclusively by this service (database campusdash_delivery); other services use the REST API.

CREATE TABLE campus_locations (
    id      BIGINT IDENTITY(1,1) NOT NULL,
    name    VARCHAR(100)         NOT NULL,
    type    VARCHAR(30)          NOT NULL,
    active  BIT                  NOT NULL CONSTRAINT df_campus_locations_active DEFAULT 1,
    CONSTRAINT pk_campus_locations PRIMARY KEY (id),
    CONSTRAINT uq_campus_locations_name UNIQUE (name),
    CONSTRAINT ck_campus_locations_type
        CHECK (type IN ('FACULTY_BUILDING', 'LECTURE_HALL', 'LIBRARY', 'DORMITORY', 'OTHER'))
);

CREATE TABLE deliveries (
    id              BIGINT IDENTITY(1,1) NOT NULL,
    order_id        BIGINT               NOT NULL,
    customer_id     BIGINT               NOT NULL,
    restaurant_id   BIGINT               NOT NULL,
    location_id     BIGINT               NOT NULL,
    courier_id      BIGINT               NULL,
    status          VARCHAR(20)          NOT NULL,
    scheduled_time  DATETIME2(6)         NULL,
    created_at      DATETIME2(6)         NOT NULL,
    assigned_at     DATETIME2(6)         NULL,
    delivered_at    DATETIME2(6)         NULL,
    version         BIGINT               NOT NULL CONSTRAINT df_deliveries_version DEFAULT 0,
    CONSTRAINT pk_deliveries PRIMARY KEY (id),
    CONSTRAINT uq_deliveries_order UNIQUE (order_id),
    CONSTRAINT fk_deliveries_location FOREIGN KEY (location_id) REFERENCES campus_locations (id),
    CONSTRAINT ck_deliveries_status CHECK (status IN ('PENDING', 'ASSIGNED', 'DELIVERED')),
    CONSTRAINT ck_deliveries_courier
        CHECK ((status = 'PENDING' AND courier_id IS NULL) OR (status <> 'PENDING' AND courier_id IS NOT NULL))
);

CREATE INDEX ix_deliveries_status_created ON deliveries (status, created_at);

CREATE TABLE notifications (
    id              BIGINT IDENTITY(1,1) NOT NULL,
    recipient_type  VARCHAR(20)  NOT NULL,
    recipient_id    BIGINT       NOT NULL,
    order_id        BIGINT       NOT NULL,
    order_status    VARCHAR(30)  NOT NULL,
    message         VARCHAR(500) NOT NULL,
    sent_at         DATETIME2(6) NOT NULL,
    CONSTRAINT pk_notifications PRIMARY KEY (id),
    CONSTRAINT ck_notifications_recipient_type CHECK (recipient_type IN ('USER', 'RESTAURANT'))
);

CREATE INDEX ix_notifications_recipient ON notifications (recipient_type, recipient_id, sent_at);
CREATE INDEX ix_notifications_order_status ON notifications (order_id, order_status);
