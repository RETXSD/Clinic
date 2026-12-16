-- Migration 009: appointment cancellation history and refund tracking.
-- Run once, back up the database first, and apply after migration 008.

USE clinic;

ALTER TABLE appointments
    ADD COLUMN cancelled_at DATETIME NULL AFTER status,
    ADD COLUMN cancelled_by ENUM('PATIENT','RECEPTIONIST','SYSTEM') NULL AFTER cancelled_at,
    ADD COLUMN cancel_reason VARCHAR(200) NULL AFTER cancelled_by;

ALTER TABLE payment_orders
    ADD COLUMN refund_status ENUM('NONE','REQUESTED','REFUNDED') NOT NULL DEFAULT 'NONE' AFTER status,
    ADD COLUMN refund_requested_at DATETIME NULL AFTER refund_status,
    ADD COLUMN refunded_at DATETIME NULL AFTER refund_requested_at;

CREATE TABLE appointment_events (
    id INT NOT NULL AUTO_INCREMENT,
    appointment_id INT NOT NULL,
    event_type VARCHAR(40) NOT NULL,
    actor_role VARCHAR(20) NOT NULL,
    actor_id INT NULL,
    from_date DATE NULL,
    from_time TIME NULL,
    to_date DATE NULL,
    to_time TIME NULL,
    note VARCHAR(200) NULL,
    created_at DATETIME NOT NULL,
    PRIMARY KEY (id),
    KEY idx_events_appointment (appointment_id, id),
    CONSTRAINT fk_event_appointment
        FOREIGN KEY (appointment_id) REFERENCES appointments(id) ON DELETE CASCADE
) ENGINE=InnoDB;
