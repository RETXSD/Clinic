-- DESTRUCTIVE: run once, only after 005 is applied and task 14 schedule-based
-- booking is in use. Back up the database first.
-- Run this verification query first and continue only if it returns 0:
-- SELECT COUNT(*) FROM appointments WHERE slot_id IS NOT NULL AND end_time IS NULL;

USE clinic;

ALTER TABLE appointments
    DROP FOREIGN KEY fk_appt_slot,
    DROP INDEX idx_appointments_slot_status,
    DROP COLUMN slot_id;

DROP TABLE appointment_slots;
