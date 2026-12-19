-- ============================================
-- ClinicIS demo data
-- DEMO DATA ONLY. All demo accounts share the same password. NEVER LOAD IN PRODUCTION.
-- Run after database/schema.sql.
-- Demo password for every account: password
-- BCrypt hash generated for the password above.
-- Re-running refreshes appointment scenarios tagged DEMO-SEED:% and their linked demo orders;
-- it also restores demo accounts/services and adds missing demo schedules.
-- ============================================

USE clinic;

-- Login accounts
INSERT INTO users (name, email, password, role)
VALUES
    ('Demo Patient', 'patient@clinic.test',
     '$2a$10$N4OorL/T7rCGRf9vzqcc7uOGEGT1e0g0G28nxJmBPyP2.8kd2.Noe', 'PATIENT'),
    ('Demo Receptionist', 'receptionist@clinic.test',
     '$2a$10$N4OorL/T7rCGRf9vzqcc7uOGEGT1e0g0G28nxJmBPyP2.8kd2.Noe', 'RECEPTIONIST'),
    ('Demo Doctor', 'doctor@clinic.test',
     '$2a$10$N4OorL/T7rCGRf9vzqcc7uOGEGT1e0g0G28nxJmBPyP2.8kd2.Noe', 'DOCTOR'),
    ('Demo Admin', 'admin@clinic.test',
     '$2a$10$N4OorL/T7rCGRf9vzqcc7uOGEGT1e0g0G28nxJmBPyP2.8kd2.Noe', 'ADMIN')
ON DUPLICATE KEY UPDATE
    name = VALUES(name),
    password = VALUES(password),
    role = VALUES(role);

SET @doctor_user_id = (
    SELECT id FROM users WHERE email = 'doctor@clinic.test' LIMIT 1
);

-- Active doctor shown in the patient booking form
INSERT INTO doctors (user_id, name, specialization, is_active)
SELECT @doctor_user_id, 'Dr. Andi Pratama', 'GENERAL', TRUE
WHERE NOT EXISTS (
    SELECT 1
    FROM doctors
    WHERE name = 'Dr. Andi Pratama'
      AND specialization = 'GENERAL'
);

UPDATE doctors
SET user_id = @doctor_user_id
WHERE name = 'Dr. Andi Pratama'
  AND specialization = 'GENERAL'
  AND user_id IS NULL;

SET @doctor_id = (
    SELECT id
    FROM doctors
    WHERE name = 'Dr. Andi Pratama'
      AND specialization = 'GENERAL'
    ORDER BY id
    LIMIT 1
);

INSERT INTO doctor_schedules (doctor_id, day_of_week, start_time, end_time, quota)
SELECT @doctor_id, schedule_day.day_of_week, '08:00:00', '16:00:00', 10
FROM (
    SELECT 'MONDAY' AS day_of_week
    UNION ALL SELECT 'TUESDAY'
    UNION ALL SELECT 'WEDNESDAY'
    UNION ALL SELECT 'THURSDAY'
    UNION ALL SELECT 'FRIDAY'
) AS schedule_day
WHERE NOT EXISTS (
    SELECT 1
    FROM doctor_schedules existing_schedule
    WHERE existing_schedule.doctor_id = @doctor_id
      AND existing_schedule.day_of_week = schedule_day.day_of_week
);

-- Active services shown in the patient booking form
INSERT INTO clinic_services
    (code, name, type, specialization, description, price, duration_minutes, is_active)
VALUES
    ('GENERAL-CONSULT', 'General Consultation', 'SPECIALIST', 'GENERAL',
     'Basic consultation with a general practitioner.', 75000, 30, TRUE),
    ('INTERNAL-MEDICINE-CONSULT', 'Internal Medicine Consultation', 'SPECIALIST', 'INTERNAL_MEDICINE',
     'Consultation with an internal medicine specialist.', 75000, 30, TRUE),
    ('CARDIOLOGY-CONSULT', 'Cardiology Consultation', 'SPECIALIST', 'CARDIOLOGY',
     'Consultation with a cardiology specialist.', 75000, 30, TRUE),
    ('DERMATOLOGY-CONSULT', 'Dermatology Consultation', 'SPECIALIST', 'DERMATOLOGY',
     'Consultation with a dermatology specialist.', 75000, 30, TRUE),
    ('PEDIATRICS-CONSULT', 'Pediatrics Consultation', 'SPECIALIST', 'PEDIATRICS',
     'Consultation with a pediatric specialist.', 75000, 30, TRUE),
    ('OPHTHALMOLOGY-CONSULT', 'Ophthalmology Consultation', 'SPECIALIST', 'OPHTHALMOLOGY',
     'Consultation with an eye specialist.', 75000, 30, TRUE),
    ('NEUROLOGY-CONSULT', 'Neurology Consultation', 'SPECIALIST', 'NEUROLOGY',
     'Consultation with a neurology specialist.', 75000, 30, TRUE),
    ('ORTHOPEDICS-CONSULT', 'Orthopedics Consultation', 'SPECIALIST', 'ORTHOPEDICS',
     'Consultation with an orthopedic specialist.', 75000, 30, TRUE),
    ('ENT-CONSULT', 'ENT Consultation', 'SPECIALIST', 'ENT',
     'Consultation with an ear, nose, and throat specialist.', 75000, 30, TRUE),
    ('PSYCHIATRY-CONSULT', 'Psychiatry Consultation', 'SPECIALIST', 'PSYCHIATRY',
     'Consultation with a psychiatry specialist.', 75000, 30, TRUE),
    ('UROLOGY-CONSULT', 'Urology Consultation', 'SPECIALIST', 'UROLOGY',
     'Consultation with a urology specialist.', 75000, 30, TRUE),
    ('OBSTETRICS-CONSULT', 'Obstetrics Consultation', 'SPECIALIST', 'OBSTETRICS',
     'Consultation with an obstetrics specialist.', 75000, 30, TRUE),
    ('RADIOLOGY-CONSULT', 'Radiology Consultation', 'SPECIALIST', 'RADIOLOGY',
     'Consultation with a radiology specialist.', 75000, 30, TRUE),
    ('ANESTHESIOLOGY-CONSULT', 'Anesthesiology Consultation', 'SPECIALIST', 'ANESTHESIOLOGY',
     'Consultation with an anesthesiology specialist.', 75000, 30, TRUE),
    ('EMERGENCY-CONSULT', 'Emergency Consultation', 'SPECIALIST', 'EMERGENCY',
     'Consultation with an emergency medicine specialist.', 75000, 30, TRUE),
    ('MCU-BASIC', 'Basic Medical Check Up', 'MCU', 'GENERAL',
     'Basic health examination package.', 150000, 60, TRUE)
ON DUPLICATE KEY UPDATE
    name = VALUES(name),
    type = VALUES(type),
    specialization = VALUES(specialization),
    description = VALUES(description),
    price = VALUES(price),
    duration_minutes = VALUES(duration_minutes),
    is_active = VALUES(is_active);

-- Optional medicine data for the receptionist dashboard
INSERT INTO medicines (name, unit, price, stock, reserved_stock)
SELECT 'Paracetamol 500 mg', 'tablet', 2000, 100, 0
WHERE NOT EXISTS (
    SELECT 1 FROM medicines WHERE name = 'Paracetamol 500 mg'
);

INSERT INTO medicines (name, unit, price, stock, reserved_stock)
SELECT 'Amoxicillin 500 mg', 'capsule', 3500, 50, 0
WHERE NOT EXISTS (
    SELECT 1 FROM medicines WHERE name = 'Amoxicillin 500 mg'
);

-- Additional demo patient. All demo logins use the shared password documented above.
INSERT INTO users (name, email, password, role)
VALUES ('Demo Patient Two', 'patient2@clinic.test',
        '$2a$10$N4OorL/T7rCGRf9vzqcc7uOGEGT1e0g0G28nxJmBPyP2.8kd2.Noe', 'PATIENT')
ON DUPLICATE KEY UPDATE
    name = VALUES(name),
    password = VALUES(password),
    role = VALUES(role);

-- Add a demo doctor profile for each specialty so every demo service has availability.
-- Only Dr. Andi has a doctor login; the other profiles are for booking demonstrations.
INSERT INTO doctors (user_id, name, specialization, is_active)
SELECT NULL, CONCAT('Dr. Demo ', REPLACE(service_specialization.specialization, '_', ' ')),
       service_specialization.specialization, TRUE
FROM (
    SELECT DISTINCT specialization
    FROM clinic_services
    WHERE specialization IS NOT NULL AND specialization <> 'GENERAL'
) AS service_specialization
WHERE NOT EXISTS (
    SELECT 1
    FROM doctors existing_doctor
    WHERE existing_doctor.name = CONCAT('Dr. Demo ', REPLACE(service_specialization.specialization, '_', ' '))
      AND existing_doctor.specialization = service_specialization.specialization
);

-- Demo doctors are available every day, making the booking page useful regardless of demo date.
INSERT INTO doctor_schedules (doctor_id, day_of_week, start_time, end_time, quota)
SELECT demo_doctor.id, demo_day.day_of_week, '08:00:00', '16:00:00', 10
FROM doctors AS demo_doctor
CROSS JOIN (
    SELECT 'MONDAY' AS day_of_week
    UNION ALL SELECT 'TUESDAY'
    UNION ALL SELECT 'WEDNESDAY'
    UNION ALL SELECT 'THURSDAY'
    UNION ALL SELECT 'FRIDAY'
    UNION ALL SELECT 'SATURDAY'
    UNION ALL SELECT 'SUNDAY'
) AS demo_day
WHERE (demo_doctor.name = 'Dr. Andi Pratama' OR demo_doctor.name LIKE 'Dr. Demo %')
  AND NOT EXISTS (
      SELECT 1
      FROM doctor_schedules existing_schedule
      WHERE existing_schedule.doctor_id = demo_doctor.id
        AND existing_schedule.day_of_week = demo_day.day_of_week
  );

-- Re-running this demo seeder refreshes only appointments marked by this file.
-- Their related demo orders and pharmacy transactions are removed first; all other data stays intact.
DELETE demo_transaction
FROM transactions AS demo_transaction
JOIN prescriptions AS demo_prescription
  ON demo_prescription.id = demo_transaction.prescription_id
JOIN medical_records AS demo_record
  ON demo_record.id = demo_prescription.medical_record_id
JOIN appointments AS demo_appointment
  ON demo_appointment.id = demo_record.appointment_id
WHERE demo_appointment.notes LIKE 'DEMO-SEED:%';

DELETE demo_order
FROM payment_orders AS demo_order
JOIN appointments AS demo_appointment
  ON demo_appointment.id = demo_order.reference_id
 AND demo_order.order_type = 'APPOINTMENT'
WHERE demo_appointment.notes LIKE 'DEMO-SEED:%';

DELETE FROM appointments
WHERE notes LIKE 'DEMO-SEED:%';

-- Dates are relative to the MySQL server's current date so the patient pages show current examples.
DROP TEMPORARY TABLE IF EXISTS demo_seed_scenarios;
CREATE TEMPORARY TABLE demo_seed_scenarios (
    scenario_key VARCHAR(40) NOT NULL PRIMARY KEY,
    patient_email VARCHAR(100) NOT NULL,
    date_offset INT NOT NULL,
    appointment_status VARCHAR(40) NOT NULL,
    seat_no INT UNSIGNED NULL,
    reschedule_reason VARCHAR(40) NULL,
    cancelled_by VARCHAR(20) NULL,
    cancel_reason VARCHAR(200) NULL
);

INSERT INTO demo_seed_scenarios
    (scenario_key, patient_email, date_offset, appointment_status, seat_no,
     reschedule_reason, cancelled_by, cancel_reason)
VALUES
    ('AWAITING_PAYMENT', 'patient@clinic.test', 1, 'APPROVED_AWAITING_PAYMENT', 1, NULL, NULL, NULL),
    ('CONFIRMED', 'patient@clinic.test', 2, 'CONFIRMED', 1, NULL, NULL, NULL),
    ('PENDING_RESCHEDULE', 'patient@clinic.test', 3, 'PENDING_RESCHEDULE', NULL, 'DOCTOR_ABSENT', NULL, NULL),
    ('RECEPTION_PENDING', 'patient2@clinic.test', 4, 'PENDING', 1, NULL, NULL, NULL),
    ('DONE', 'patient2@clinic.test', -1, 'DONE', 1, NULL, NULL, NULL),
    ('REFUND_REQUESTED', 'patient@clinic.test', 5, 'CANCELLED', NULL, NULL,
     'PATIENT', 'Demo cancellation; refund request awaits receptionist.');

INSERT INTO appointments
    (patient_id, doctor_id, type, specialization, `date`, time, end_time,
     schedule_id, seat_no, service_id, service_name_snapshot, service_price_snapshot,
     status, reschedule_reason, reschedule_requested_at, cancelled_at, cancelled_by,
     cancel_reason, notes)
SELECT demo_patient.id, demo_doctor.id, 'SPECIALIST', 'GENERAL',
       DATE_ADD(CURDATE(), INTERVAL demo_scenario.date_offset DAY),
       demo_schedule.start_time, demo_schedule.end_time, demo_schedule.id, demo_scenario.seat_no,
       demo_service.id, demo_service.name, demo_service.price,
       demo_scenario.appointment_status, demo_scenario.reschedule_reason,
       CASE WHEN demo_scenario.appointment_status = 'PENDING_RESCHEDULE' THEN NOW() ELSE NULL END,
       CASE WHEN demo_scenario.appointment_status = 'CANCELLED' THEN NOW() ELSE NULL END,
       demo_scenario.cancelled_by, demo_scenario.cancel_reason,
       CONCAT('DEMO-SEED:', demo_scenario.scenario_key)
FROM demo_seed_scenarios AS demo_scenario
JOIN users AS demo_patient ON demo_patient.email = demo_scenario.patient_email
JOIN doctors AS demo_doctor
  ON demo_doctor.id = @doctor_id AND demo_doctor.specialization = 'GENERAL'
JOIN clinic_services AS demo_service ON demo_service.code = 'GENERAL-CONSULT'
JOIN doctor_schedules AS demo_schedule
  ON demo_schedule.doctor_id = demo_doctor.id
 AND demo_schedule.day_of_week = ELT(
       DAYOFWEEK(DATE_ADD(CURDATE(), INTERVAL demo_scenario.date_offset DAY)),
       'SUNDAY', 'MONDAY', 'TUESDAY', 'WEDNESDAY', 'THURSDAY', 'FRIDAY', 'SATURDAY'
     )
 AND demo_schedule.start_time = '08:00:00'
 AND demo_schedule.end_time = '16:00:00';

-- Appointment lifecycle examples: unpaid, paid, refund requested, completed and waiting for receptionist.
INSERT INTO payment_orders
    (order_code, patient_id, order_type, reference_id, description, total_amount,
     status, refund_status, refund_requested_at, paid_at)
SELECT CONCAT('DEMO-APPT-', demo_scenario.scenario_key), demo_patient.id, 'APPOINTMENT',
       demo_appointment.id, demo_appointment.service_name_snapshot,
       demo_appointment.service_price_snapshot,
       CASE WHEN demo_scenario.scenario_key = 'AWAITING_PAYMENT' THEN 'UNPAID' ELSE 'PAID' END,
       CASE WHEN demo_scenario.scenario_key = 'REFUND_REQUESTED' THEN 'REQUESTED' ELSE 'NONE' END,
       CASE WHEN demo_scenario.scenario_key = 'REFUND_REQUESTED' THEN NOW() ELSE NULL END,
       CASE WHEN demo_scenario.scenario_key = 'AWAITING_PAYMENT' THEN NULL ELSE NOW() END
FROM demo_seed_scenarios AS demo_scenario
JOIN users AS demo_patient ON demo_patient.email = demo_scenario.patient_email
JOIN appointments AS demo_appointment
  ON demo_appointment.notes = CONCAT('DEMO-SEED:', demo_scenario.scenario_key)
WHERE demo_scenario.scenario_key IN
    ('AWAITING_PAYMENT', 'CONFIRMED', 'PENDING_RESCHEDULE', 'DONE', 'REFUND_REQUESTED');

INSERT INTO payment_attempts
    (order_id, gateway_order_id, status, gateway_transaction_id, payment_type,
     gross_amount, created_at, paid_at)
SELECT demo_order.id, CONCAT('DEMO-GW-', demo_order.id), 'PAID',
       CONCAT('DEMO-TXN-', demo_order.id), 'credit_card', demo_order.total_amount, NOW(), NOW()
FROM payment_orders AS demo_order
WHERE demo_order.order_code IN (
    'DEMO-APPT-CONFIRMED', 'DEMO-APPT-PENDING_RESCHEDULE', 'DEMO-APPT-REFUND_REQUESTED',
    'DEMO-APPT-DONE'
);

INSERT INTO queue (appointment_id, doctor_id, queue_date, queue_number, status)
SELECT demo_appointment.id, demo_appointment.doctor_id, demo_appointment.`date`, 1,
       CASE WHEN demo_appointment.status = 'DONE' THEN 'DONE' ELSE 'WAITING' END
FROM appointments AS demo_appointment
WHERE demo_appointment.notes IN ('DEMO-SEED:CONFIRMED', 'DEMO-SEED:DONE');

-- One completed visit is available in the patient record workflow; its prescription awaits reception processing.
INSERT INTO medical_records (appointment_id, doctor_id, complaint, diagnosis, notes)
SELECT demo_appointment.id, demo_appointment.doctor_id,
       'Routine follow-up for a mild headache.', 'Tension headache; no urgent findings.',
       'Demo record. Use this case to show the patient medical-record page.'
FROM appointments AS demo_appointment
WHERE demo_appointment.notes = 'DEMO-SEED:DONE';

INSERT INTO prescriptions (medical_record_id, status)
SELECT demo_record.id, 'PENDING'
FROM medical_records AS demo_record
JOIN appointments AS demo_appointment ON demo_appointment.id = demo_record.appointment_id
WHERE demo_appointment.notes = 'DEMO-SEED:DONE';

INSERT INTO prescription_items (prescription_id, medicine_id, quantity, dosage_instructions)
SELECT demo_prescription.id, demo_medicine.id, 2, 'Take one tablet as directed by the clinician.'
FROM prescriptions AS demo_prescription
JOIN medical_records AS demo_record ON demo_record.id = demo_prescription.medical_record_id
JOIN appointments AS demo_appointment ON demo_appointment.id = demo_record.appointment_id
JOIN medicines AS demo_medicine ON demo_medicine.name = 'Paracetamol 500 mg'
WHERE demo_appointment.notes = 'DEMO-SEED:DONE';

-- Two unexpired options for the patient rescheduling example.
INSERT INTO reschedule_offers
    (appointment_id, schedule_id, offer_date, status, created_at, expires_at)
SELECT demo_appointment.id, demo_schedule.id,
       DATE_ADD(CURDATE(), INTERVAL offer_day.date_offset DAY), 'OFFERED', NOW(),
       DATE_ADD(NOW(), INTERVAL 48 HOUR)
FROM appointments AS demo_appointment
JOIN doctors AS demo_doctor ON demo_doctor.id = demo_appointment.doctor_id
CROSS JOIN (
    SELECT 5 AS date_offset
    UNION ALL SELECT 6
) AS offer_day
JOIN doctor_schedules AS demo_schedule
  ON demo_schedule.doctor_id = demo_doctor.id
 AND demo_schedule.day_of_week = ELT(
       DAYOFWEEK(DATE_ADD(CURDATE(), INTERVAL offer_day.date_offset DAY)),
       'SUNDAY', 'MONDAY', 'TUESDAY', 'WEDNESDAY', 'THURSDAY', 'FRIDAY', 'SATURDAY'
     )
 AND demo_schedule.start_time = '08:00:00'
 AND demo_schedule.end_time = '16:00:00'
WHERE demo_appointment.notes = 'DEMO-SEED:PENDING_RESCHEDULE';

INSERT INTO appointment_events
    (appointment_id, event_type, actor_role, actor_id, from_date, from_time, note, created_at)
SELECT demo_appointment.id, 'RESCHEDULE_OFFERED', 'SYSTEM', NULL,
       demo_appointment.`date`, demo_appointment.time, 'DOCTOR_ABSENT', NOW()
FROM appointments AS demo_appointment
WHERE demo_appointment.notes = 'DEMO-SEED:PENDING_RESCHEDULE';

INSERT INTO appointment_events
    (appointment_id, event_type, actor_role, actor_id, from_date, from_time, note, created_at)
SELECT demo_appointment.id, 'REFUND_REQUESTED', 'PATIENT', demo_appointment.patient_id,
       demo_appointment.`date`, demo_appointment.time, demo_appointment.cancel_reason, NOW()
FROM appointments AS demo_appointment
WHERE demo_appointment.notes = 'DEMO-SEED:REFUND_REQUESTED';

INSERT INTO appointment_events
    (appointment_id, event_type, actor_role, actor_id, from_date, from_time, note, created_at)
SELECT demo_appointment.id, 'CANCELLED', 'PATIENT', demo_appointment.patient_id,
       demo_appointment.`date`, demo_appointment.time, demo_appointment.cancel_reason, NOW()
FROM appointments AS demo_appointment
WHERE demo_appointment.notes = 'DEMO-SEED:REFUND_REQUESTED';

DROP TEMPORARY TABLE demo_seed_scenarios;
