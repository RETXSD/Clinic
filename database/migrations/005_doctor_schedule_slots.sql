-- Run once only. Back up the database before applying this migration.
-- Adds per-doctor schedule quotas and appointment references for the derived schedule-slot model.
USE clinic;

ALTER TABLE doctor_schedules
    ADD COLUMN quota INT UNSIGNED NOT NULL DEFAULT 10 AFTER end_time,
    ADD CONSTRAINT chk_doctor_schedule_quota CHECK (quota > 0);

ALTER TABLE appointments
    ADD COLUMN end_time TIME NULL AFTER time,
    ADD COLUMN schedule_id INT NULL AFTER slot_id,
    ADD KEY idx_appointments_schedule_date_status (schedule_id, date, status),
    ADD CONSTRAINT fk_appt_schedule
        FOREIGN KEY (schedule_id) REFERENCES doctor_schedules(id) ON DELETE SET NULL;

UPDATE appointments a
JOIN appointment_slots s ON a.slot_id = s.id
SET a.end_time = s.end_time;

UPDATE clinic_services
SET specialization = 'GENERAL'
WHERE type = 'MCU' AND specialization IS NULL;
