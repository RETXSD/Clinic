-- ============================================
--  Clinic Information System — Database Setup
-- ============================================

CREATE DATABASE IF NOT EXISTS clinic
  CHARACTER SET utf8mb4
  COLLATE utf8mb4_unicode_ci;

USE clinic;

-- ============================================
--  1. USERS
--     Stores all login-capable roles:
--     ADMIN, RECEPTIONIST, PATIENT, DOCTOR
-- ============================================
CREATE TABLE users (
                       id          INT          NOT NULL AUTO_INCREMENT,
                       name        VARCHAR(100) NOT NULL,
                       email       VARCHAR(100) NOT NULL,
                       password    VARCHAR(255) NOT NULL,   -- BCrypt hashed
                       role        ENUM('ADMIN','RECEPTIONIST','PATIENT','DOCTOR') NOT NULL,
                       created_at  TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
                       PRIMARY KEY (id),
                       UNIQUE KEY uq_users_email (email)
) ENGINE=InnoDB;

-- ============================================
--  2. DOCTORS
--     Reference data for doctors.
--     user_id is nullable — only set when the
--     doctor has a portal login account.
-- ============================================
CREATE TABLE doctors (
                         id              INT          NOT NULL AUTO_INCREMENT,
                         user_id         INT          DEFAULT NULL,
                         name            VARCHAR(100) NOT NULL,
                         specialization  ENUM(
        'GENERAL',
        'INTERNAL_MEDICINE',
        'CARDIOLOGY',
        'DERMATOLOGY',
        'PEDIATRICS',
        'OPHTHALMOLOGY',
        'NEUROLOGY',
        'ORTHOPEDICS',
        'ENT',
        'PSYCHIATRY',
        'UROLOGY',
        'OBSTETRICS',
        'RADIOLOGY',
        'ANESTHESIOLOGY',
        'EMERGENCY'
    ) NOT NULL DEFAULT 'GENERAL',
                         is_active       BOOLEAN      NOT NULL DEFAULT TRUE,
                         PRIMARY KEY (id),
                         CONSTRAINT fk_doctors_user
                             FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE SET NULL
) ENGINE=InnoDB;

-- ============================================
--  3. DOCTOR_SCHEDULES
--     Defines each doctor's practice days and
--     hours. Used to validate appointment booking.
-- ============================================
CREATE TABLE doctor_schedules (
                                  id           INT  NOT NULL AUTO_INCREMENT,
                                  doctor_id    INT  NOT NULL,
                                  day_of_week  ENUM('MONDAY','TUESDAY','WEDNESDAY','THURSDAY','FRIDAY','SATURDAY','SUNDAY') NOT NULL,
                                  start_time   TIME NOT NULL,
                                  end_time     TIME NOT NULL,
                                  quota        INT UNSIGNED NOT NULL DEFAULT 10,
                                  PRIMARY KEY (id),
                                  CONSTRAINT chk_doctor_schedule_quota CHECK (quota > 0),
                                  CONSTRAINT fk_schedule_doctor
                                      FOREIGN KEY (doctor_id) REFERENCES doctors(id) ON DELETE CASCADE
) ENGINE=InnoDB;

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

-- ============================================
--  4. APPOINTMENTS
--     Core table. Stores all appointment data
--     and lifecycle status.
--     updated_at tracks the last state change.
-- ============================================
CREATE TABLE clinic_services (
                                id              INT          NOT NULL AUTO_INCREMENT,
                                code            VARCHAR(40)  NOT NULL,
                                name            VARCHAR(150) NOT NULL,
                                type            ENUM('SPECIALIST','MCU') NOT NULL,
                                specialization  VARCHAR(40)  DEFAULT NULL,
                                description     VARCHAR(500) DEFAULT NULL,
                                price           DECIMAL(10,2) NOT NULL,
                                duration_minutes INT         NOT NULL DEFAULT 30,
                                is_active       BOOLEAN      NOT NULL DEFAULT TRUE,
                                created_at      TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
                                updated_at      TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
                                PRIMARY KEY (id),
                                UNIQUE KEY uq_clinic_service_code (code),
                                CONSTRAINT chk_clinic_service_price CHECK (price > 0)
) ENGINE=InnoDB;

CREATE TABLE appointments (
                              id               INT       NOT NULL AUTO_INCREMENT,
                              patient_id       INT       NOT NULL,
                              doctor_id        INT       DEFAULT NULL,
                              receptionist_id  INT       DEFAULT NULL,
                              type             ENUM('SPECIALIST','MCU') NOT NULL,
                              specialization   VARCHAR(40) DEFAULT NULL,
                              date             DATE      NOT NULL,
                              time             TIME      NOT NULL,
                              end_time         TIME      NULL,
                              schedule_id      INT       NULL,
                              seat_no          INT UNSIGNED NULL,
                              reschedule_count TINYINT UNSIGNED NOT NULL DEFAULT 0,
                              reschedule_reason ENUM('DOCTOR_ABSENT','NOT_EXAMINED') NULL,
                              reschedule_requested_at DATETIME NULL,
                              service_id       INT       DEFAULT NULL,
                              service_name_snapshot VARCHAR(150) DEFAULT NULL,
                              service_price_snapshot DECIMAL(10,2) DEFAULT NULL,
                              status           ENUM('PENDING','APPROVED_AWAITING_PAYMENT','CONFIRMED','DONE','CANCELLED','PENDING_RESCHEDULE')
                               NOT NULL DEFAULT 'PENDING',
                              cancelled_at     DATETIME  NULL,
                              cancelled_by     ENUM('PATIENT','RECEPTIONIST','SYSTEM') NULL,
                              cancel_reason    VARCHAR(200) NULL,
                              active_booking_key VARCHAR(40) GENERATED ALWAYS AS
                                  (IF(schedule_id IS NULL OR status='CANCELLED', NULL,
                                      CONCAT(patient_id, ':', schedule_id, ':', `date`))) VIRTUAL,
                              notes            TEXT      DEFAULT NULL,
                              created_at       TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
                              updated_at       TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
                              PRIMARY KEY (id),
                              KEY idx_appointments_schedule_date_status (schedule_id, date, status),
                              UNIQUE KEY uq_appointment_seat (schedule_id, date, seat_no),
                              UNIQUE KEY uq_active_patient_slot (active_booking_key),
                              CONSTRAINT fk_appt_patient
                                  FOREIGN KEY (patient_id)      REFERENCES users(id)   ON DELETE CASCADE,
                              CONSTRAINT fk_appt_doctor
                                  FOREIGN KEY (doctor_id)       REFERENCES doctors(id) ON DELETE SET NULL,
                              CONSTRAINT fk_appt_receptionist
                                  FOREIGN KEY (receptionist_id) REFERENCES users(id)   ON DELETE SET NULL,
                              CONSTRAINT fk_appt_service
                                  FOREIGN KEY (service_id) REFERENCES clinic_services(id) ON DELETE SET NULL,
                              CONSTRAINT fk_appt_schedule
                                  FOREIGN KEY (schedule_id) REFERENCES doctor_schedules(id) ON DELETE SET NULL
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

CREATE TABLE appointment_events (
                                   id              INT NOT NULL AUTO_INCREMENT,
                                   appointment_id  INT NOT NULL,
                                   event_type      VARCHAR(40) NOT NULL,
                                   actor_role      VARCHAR(20) NOT NULL,
                                   actor_id        INT NULL,
                                   from_date       DATE NULL,
                                   from_time       TIME NULL,
                                   to_date         DATE NULL,
                                   to_time         TIME NULL,
                                   note            VARCHAR(200) NULL,
                                   created_at      DATETIME NOT NULL,
                                   PRIMARY KEY (id),
                                   KEY idx_events_appointment (appointment_id, id),
                                   CONSTRAINT fk_event_appointment
                                       FOREIGN KEY (appointment_id) REFERENCES appointments(id) ON DELETE CASCADE
) ENGINE=InnoDB;

-- ============================================
--  5. MEDICAL_RECORDS
--     Stores consultation results per appointment.
--     One-to-one with appointments (UNIQUE on
--     appointment_id).
-- ============================================
CREATE TABLE medical_records (
                                 id              INT       NOT NULL AUTO_INCREMENT,
                                 appointment_id  INT       NOT NULL,
                                 doctor_id       INT       NOT NULL,
                                 complaint       TEXT      NOT NULL,
                                 diagnosis       TEXT      NOT NULL,
                                 notes           TEXT      DEFAULT NULL,
                                 created_at      TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
                                 PRIMARY KEY (id),
                                 UNIQUE KEY uq_medical_record_appt (appointment_id),
                                 CONSTRAINT fk_mr_appointment
                                     FOREIGN KEY (appointment_id) REFERENCES appointments(id) ON DELETE CASCADE,
                                 CONSTRAINT fk_mr_doctor
                                     FOREIGN KEY (doctor_id)      REFERENCES doctors(id)      ON DELETE RESTRICT
) ENGINE=InnoDB;

-- ============================================
--  6. MEDICINES
--     Master data for all medicines available
--     in the clinic.
-- ============================================
CREATE TABLE medicines (
                           id      INT            NOT NULL AUTO_INCREMENT,
                           name    VARCHAR(150)   NOT NULL,
                           unit    VARCHAR(50)    NOT NULL,   -- e.g. tablet, bottle, capsule
                           price   DECIMAL(10,2)  NOT NULL,
                           stock   INT            NOT NULL DEFAULT 0,
                           reserved_stock INT     NOT NULL DEFAULT 0,
                           PRIMARY KEY (id)
) ENGINE=InnoDB;

-- ============================================
--  7. PRESCRIPTIONS
--     Header table, one per medical record.
--     Acts as the bridge between doctor orders
--     and receptionist dispensing.
--
--     Status lifecycle:
--       PENDING   → doctor wrote it, not yet processed
--       DISPENSED → patient bought medicines; transaction created
--       SKIPPED   → patient declined; no transaction created
-- ============================================
CREATE TABLE prescriptions (
                               id                INT       NOT NULL AUTO_INCREMENT,
                               medical_record_id INT       NOT NULL,
                               status            ENUM('PENDING','READY_FOR_PAYMENT','READY_FOR_PICKUP','DISPENSED','SKIPPED') NOT NULL DEFAULT 'PENDING',
                               processed_by      INT       DEFAULT NULL,
                               processed_at      TIMESTAMP NULL DEFAULT NULL,
                               PRIMARY KEY (id),
                               UNIQUE KEY uq_prescription_mr (medical_record_id),
                               CONSTRAINT fk_prescription_mr
                                   FOREIGN KEY (medical_record_id) REFERENCES medical_records(id) ON DELETE CASCADE,
                               CONSTRAINT fk_prescription_receptionist
                                   FOREIGN KEY (processed_by) REFERENCES users(id) ON DELETE SET NULL
) ENGINE=InnoDB;

-- ============================================
--  8. PRESCRIPTION_ITEMS
--     Detail lines of each prescription.
--     Receptionist can adjust qty when dispensing.
-- ============================================
CREATE TABLE prescription_items (
                                    id                  INT          NOT NULL AUTO_INCREMENT,
                                    prescription_id     INT          NOT NULL,
                                    medicine_id         INT          NOT NULL,
                                    quantity            INT          NOT NULL,
                                    dosage_instructions VARCHAR(255) DEFAULT NULL,   -- e.g. "3x1 after meals"
                                    PRIMARY KEY (id),
                                    CONSTRAINT fk_pi_prescription
                                        FOREIGN KEY (prescription_id) REFERENCES prescriptions(id) ON DELETE CASCADE,
                                    CONSTRAINT fk_pi_medicine
                                        FOREIGN KEY (medicine_id)     REFERENCES medicines(id)     ON DELETE RESTRICT
) ENGINE=InnoDB;

-- ============================================
--  9. TRANSACTIONS
--     Created ONLY when a prescription is
--     DISPENSED (patient buys medicines).
--     Payment is always cash / face-to-face,
--     so existence of the record = PAID.
--     No payment status column needed.
-- ============================================
CREATE TABLE transactions (
                              id               INT           NOT NULL AUTO_INCREMENT,
                              prescription_id  INT           NOT NULL,
                              patient_id       INT           NOT NULL,
                              receptionist_id  INT           NOT NULL,
                              total_amount     DECIMAL(10,2) NOT NULL,
                              paid_at          TIMESTAMP     NOT NULL DEFAULT CURRENT_TIMESTAMP,
                              PRIMARY KEY (id),
                              UNIQUE KEY uq_transaction_prescription (prescription_id),
                              CONSTRAINT fk_tx_prescription
                                  FOREIGN KEY (prescription_id) REFERENCES prescriptions(id) ON DELETE RESTRICT,
                              CONSTRAINT fk_tx_patient
                                  FOREIGN KEY (patient_id)      REFERENCES users(id)         ON DELETE RESTRICT,
                              CONSTRAINT fk_tx_receptionist
                                  FOREIGN KEY (receptionist_id) REFERENCES users(id)         ON DELETE RESTRICT
) ENGINE=InnoDB;

-- ============================================
--  10. TRANSACTION_ITEMS
--      Line items per transaction.
--      unit_price is snapshotted at time of
--      purchase so future price changes don't
--      affect historical records.
-- ============================================
CREATE TABLE transaction_items (
                                   id              INT           NOT NULL AUTO_INCREMENT,
                                   transaction_id  INT           NOT NULL,
                                   medicine_id     INT           NOT NULL,
                                   quantity        INT           NOT NULL,
                                   unit_price      DECIMAL(10,2) NOT NULL,   -- price snapshot at time of purchase
                                   subtotal        DECIMAL(10,2) NOT NULL,   -- quantity × unit_price
                                   PRIMARY KEY (id),
                                   CONSTRAINT fk_ti_transaction
                                       FOREIGN KEY (transaction_id) REFERENCES transactions(id) ON DELETE CASCADE,
                                   CONSTRAINT fk_ti_medicine
                                       FOREIGN KEY (medicine_id)    REFERENCES medicines(id)    ON DELETE RESTRICT
) ENGINE=InnoDB;

-- ============================================
--  10. COMMERCE ORDERS / PAYMENT ATTEMPTS
--      One order per appointment or prescription;
--      each retry creates a fresh Midtrans attempt.
-- ============================================
CREATE TABLE payment_orders (
                               id             INT          NOT NULL AUTO_INCREMENT,
                               order_code     VARCHAR(50)  NOT NULL,
                               patient_id     INT          NOT NULL,
                               order_type     ENUM('APPOINTMENT','PRESCRIPTION') NOT NULL,
                               reference_id   INT          NOT NULL,
                               description    VARCHAR(180) NOT NULL,
                               total_amount   DECIMAL(10,2) NOT NULL,
                               status         ENUM('UNPAID','PAID','CANCELLED') NOT NULL DEFAULT 'UNPAID',
                               refund_status  ENUM('NONE','REQUESTED','REFUNDED') NOT NULL DEFAULT 'NONE',
                               refund_requested_at DATETIME NULL,
                               refunded_at    DATETIME NULL,
                               created_at     TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
                               paid_at        TIMESTAMP    NULL DEFAULT NULL,
                               updated_at     TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
                               PRIMARY KEY (id),
                               UNIQUE KEY uq_payment_order_code (order_code),
                               UNIQUE KEY uq_payment_order_reference (order_type, reference_id),
                               CONSTRAINT fk_payment_order_patient FOREIGN KEY (patient_id) REFERENCES users(id) ON DELETE RESTRICT,
                               CONSTRAINT chk_payment_order_amount CHECK (total_amount > 0)
) ENGINE=InnoDB;

CREATE TABLE payment_order_items (
                                    id             INT          NOT NULL AUTO_INCREMENT,
                                    order_id       INT          NOT NULL,
                                    medicine_id    INT          DEFAULT NULL,
                                    item_name      VARCHAR(150) NOT NULL,
                                    quantity       INT          NOT NULL DEFAULT 1,
                                    unit_price     DECIMAL(10,2) NOT NULL,
                                    subtotal       DECIMAL(10,2) NOT NULL,
                                    stock_reserved BOOLEAN      NOT NULL DEFAULT FALSE,
                                    PRIMARY KEY (id),
                                    CONSTRAINT fk_payment_item_order FOREIGN KEY (order_id) REFERENCES payment_orders(id) ON DELETE CASCADE,
                                    CONSTRAINT fk_payment_item_medicine FOREIGN KEY (medicine_id) REFERENCES medicines(id) ON DELETE RESTRICT,
                                    CONSTRAINT chk_payment_item_quantity CHECK (quantity > 0)
) ENGINE=InnoDB;

CREATE TABLE payment_attempts (
                                  id                       INT          NOT NULL AUTO_INCREMENT,
                                  order_id                 INT          NOT NULL,
                                  gateway_order_id         VARCHAR(50)  NOT NULL,
                                  snap_token               VARCHAR(120) DEFAULT NULL,
                                  redirect_url             VARCHAR(500) DEFAULT NULL,
                                  status                   ENUM('CREATED','PENDING','PAID','FAILED','EXPIRED','CANCELLED') NOT NULL DEFAULT 'CREATED',
                                  gateway_transaction_id   VARCHAR(100) DEFAULT NULL,
                                  payment_type             VARCHAR(50)  DEFAULT NULL,
                                  gross_amount             DECIMAL(10,2) DEFAULT NULL,
                                  created_at               TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
                                  paid_at                  TIMESTAMP    NULL DEFAULT NULL,
                                  updated_at               TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
                                  PRIMARY KEY (id),
                                  UNIQUE KEY uq_gateway_order_id (gateway_order_id),
                                  CONSTRAINT fk_payment_attempt_order FOREIGN KEY (order_id) REFERENCES payment_orders(id) ON DELETE CASCADE
) ENGINE=InnoDB;

CREATE TABLE payment_callbacks (
    id                  INT NOT NULL AUTO_INCREMENT,
    received_at         DATETIME NOT NULL,
    gateway_order_id    VARCHAR(64) NULL,
    transaction_status  VARCHAR(30) NULL,
    status_code         VARCHAR(10) NULL,
    signature_valid     TINYINT(1) NOT NULL,
    outcome             VARCHAR(30) NOT NULL,
    remote_addr         VARCHAR(45) NULL,
    PRIMARY KEY (id),
    KEY idx_payment_callbacks_order (gateway_order_id),
    KEY idx_payment_callbacks_received (received_at)
) ENGINE=InnoDB;

-- ============================================
--  11. NOTIFICATIONS
--      In-app notification feed.
--      Triggered on appointment/prescription
--      status changes.
-- ============================================
CREATE TABLE notifications (
                               id          INT       NOT NULL AUTO_INCREMENT,
                               user_id     INT       NOT NULL,
                               message     TEXT      NOT NULL,
                               is_read     BOOLEAN   NOT NULL DEFAULT FALSE,
                               created_at  TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
                               PRIMARY KEY (id),
                               CONSTRAINT fk_notif_user
                                   FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
) ENGINE=InnoDB;

-- ============================================
--  12. QUEUE
--      Auto-generated queue numbers per doctor
--      per day for walk-in management.
-- ============================================
CREATE TABLE queue (
                       id              INT       NOT NULL AUTO_INCREMENT,
                       appointment_id  INT       NOT NULL,
                       doctor_id       INT       NOT NULL,
                       queue_date      DATE      NOT NULL,
                       queue_number    INT       NOT NULL,
                       called_at       TIMESTAMP NULL DEFAULT NULL,
                       status          ENUM('WAITING','CALLED','DONE') NOT NULL DEFAULT 'WAITING',
                       PRIMARY KEY (id),
                       UNIQUE KEY uq_queue_appointment (appointment_id),
                       UNIQUE KEY uq_queue_doctor_date_number (doctor_id, queue_date, queue_number),
                       CONSTRAINT fk_queue_appointment
                           FOREIGN KEY (appointment_id) REFERENCES appointments(id) ON DELETE CASCADE
) ENGINE=InnoDB;
