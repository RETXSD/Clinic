-- Migration 011: doctor time off and forced-reschedule offers.
-- Run once after migration 010, and back up the database first.

USE clinic;

CREATE TABLE doctor_time_off (
    id          INT NOT NULL AUTO_INCREMENT,
    doctor_id   INT NOT NULL,
    date_from   DATE NOT NULL,
    date_to     DATE NOT NULL,
    reason      VARCHAR(160) NULL,
    created_at  DATETIME NOT NULL,
    PRIMARY KEY (id),
    KEY idx_doctor_time_off_range (doctor_id, date_from, date_to),
    CONSTRAINT chk_doctor_time_off_dates CHECK (date_to >= date_from),
    CONSTRAINT fk_doctor_time_off_doctor
        FOREIGN KEY (doctor_id) REFERENCES doctors(id) ON DELETE CASCADE
) ENGINE=InnoDB;

CREATE TABLE reschedule_offers (
    id              INT NOT NULL AUTO_INCREMENT,
    appointment_id  INT NOT NULL,
    schedule_id     INT NOT NULL,
    offer_date      DATE NOT NULL,
    status          ENUM('OFFERED','ACCEPTED','EXPIRED','SUPERSEDED') NOT NULL DEFAULT 'OFFERED',
    created_at      DATETIME NOT NULL,
    expires_at      DATETIME NOT NULL,
    PRIMARY KEY (id),
    KEY idx_reschedule_offers_appointment_status (appointment_id, status),
    CONSTRAINT fk_reschedule_offer_appointment
        FOREIGN KEY (appointment_id) REFERENCES appointments(id) ON DELETE CASCADE,
    CONSTRAINT fk_reschedule_offer_schedule
        FOREIGN KEY (schedule_id) REFERENCES doctor_schedules(id) ON DELETE CASCADE
) ENGINE=InnoDB;

ALTER TABLE appointments
    ADD COLUMN reschedule_reason ENUM('DOCTOR_ABSENT','NOT_EXAMINED') NULL AFTER reschedule_count,
    ADD COLUMN reschedule_requested_at DATETIME NULL AFTER reschedule_reason;
