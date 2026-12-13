-- Run once, after migration 007. Back up the database first.
-- Run this check first; it must return no rows:
-- SELECT patient_id, schedule_id, date, COUNT(*)
-- FROM appointments
-- WHERE schedule_id IS NOT NULL AND status <> 'CANCELLED'
-- GROUP BY patient_id, schedule_id, date
-- HAVING COUNT(*) > 1;
-- active_booking_key must be VIRTUAL: MySQL 8 and MariaDB 10.11 reject STORED generated
-- columns that reference columns with ON DELETE CASCADE or ON DELETE SET NULL.
--
-- Repair only if an earlier run stopped after adding seat_no but before adding active_booking_key:
-- run only this statement:
-- ALTER TABLE appointments ADD COLUMN active_booking_key VARCHAR(40) GENERATED ALWAYS AS (IF(schedule_id IS NULL OR status='CANCELLED', NULL, CONCAT(patient_id, ':', schedule_id, ':', `date`))) VIRTUAL AFTER status, ADD UNIQUE KEY uq_appointment_seat (schedule_id, date, seat_no), ADD UNIQUE KEY uq_active_patient_slot (active_booking_key);

USE clinic;

ALTER TABLE appointments
    ADD COLUMN seat_no INT UNSIGNED NULL AFTER schedule_id;

UPDATE appointments AS a
JOIN (
    SELECT id,
           ROW_NUMBER() OVER (PARTITION BY schedule_id, date ORDER BY id) AS assigned_seat_no
    FROM appointments
    WHERE schedule_id IS NOT NULL AND status <> 'CANCELLED'
) AS ranked ON ranked.id = a.id
SET a.seat_no = ranked.assigned_seat_no;

ALTER TABLE appointments
    ADD COLUMN active_booking_key VARCHAR(40) GENERATED ALWAYS AS
        (IF(schedule_id IS NULL OR status='CANCELLED', NULL,
            CONCAT(patient_id, ':', schedule_id, ':', `date`))) VIRTUAL AFTER status,
    ADD UNIQUE KEY uq_appointment_seat (schedule_id, date, seat_no),
    ADD UNIQUE KEY uq_active_patient_slot (active_booking_key);
