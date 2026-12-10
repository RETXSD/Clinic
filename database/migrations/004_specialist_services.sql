-- Add one bookable consultation service for every doctor specialization.
-- Run once on existing databases after migrations 002 and 003.
USE clinic;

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
     'Consultation with an emergency medicine specialist.', 75000, 30, TRUE)
ON DUPLICATE KEY UPDATE
    code = VALUES(code);
