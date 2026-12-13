-- Run once, after migration 006. Back up the database first.
-- In the clinic database, run both checks before this migration; both must return no rows:
-- (a) Duplicate queue numbers per doctor and date:
-- SELECT a.doctor_id, a.date, q.queue_number, COUNT(*)
-- FROM queue q JOIN appointments a ON a.id=q.appointment_id
-- GROUP BY a.doctor_id, a.date, q.queue_number HAVING COUNT(*)>1;
-- (b) Queue rows whose appointment has no doctor:
-- SELECT q.id, q.appointment_id
-- FROM queue q JOIN appointments a ON a.id=q.appointment_id
-- WHERE a.doctor_id IS NULL;

USE clinic;

ALTER TABLE queue
    ADD COLUMN doctor_id INT NULL AFTER appointment_id,
    ADD COLUMN queue_date DATE NULL AFTER doctor_id;

UPDATE queue q
JOIN appointments a ON a.id=q.appointment_id
SET q.doctor_id=a.doctor_id,
    q.queue_date=a.date;

ALTER TABLE queue
    MODIFY COLUMN doctor_id INT NOT NULL,
    MODIFY COLUMN queue_date DATE NOT NULL,
    ADD UNIQUE KEY uq_queue_doctor_date_number (doctor_id, queue_date, queue_number);
