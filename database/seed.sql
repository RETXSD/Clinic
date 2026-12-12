-- ============================================
-- ClinicIS demo data
-- DEMO DATA ONLY. All demo accounts share the same password. NEVER LOAD IN PRODUCTION.
-- Run after database/schema.sql.
-- Demo password for every account: password
-- BCrypt hash generated for the password above.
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
