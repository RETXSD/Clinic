-- Run once against an existing ClinicIS database after 002_commerce.sql.
USE clinic;

CREATE TABLE appointment_slots (
    id          INT NOT NULL AUTO_INCREMENT,
    slot_date   DATE NOT NULL,
    start_time  TIME NOT NULL,
    end_time    TIME NOT NULL,
    quota       INT UNSIGNED NOT NULL,
    is_active   BOOLEAN NOT NULL DEFAULT TRUE,
    created_at  TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uq_appointment_slot_period (slot_date, start_time, end_time),
    CONSTRAINT chk_appointment_slot_time CHECK (end_time > start_time),
    CONSTRAINT chk_appointment_slot_quota CHECK (quota > 0)
) ENGINE=InnoDB;

ALTER TABLE appointments
    ADD COLUMN slot_id INT DEFAULT NULL AFTER time,
    ADD INDEX idx_appointments_slot_status (slot_id, status),
    ADD CONSTRAINT fk_appt_slot
        FOREIGN KEY (slot_id) REFERENCES appointment_slots(id) ON DELETE RESTRICT;
