-- Run once against an existing ClinicIS database.
USE clinic;

CREATE TABLE clinic_services (
    id INT NOT NULL AUTO_INCREMENT,
    code VARCHAR(40) NOT NULL,
    name VARCHAR(150) NOT NULL,
    type ENUM('SPECIALIST','MCU') NOT NULL,
    specialization VARCHAR(40) DEFAULT NULL,
    description VARCHAR(500) DEFAULT NULL,
    price DECIMAL(10,2) NOT NULL,
    duration_minutes INT NOT NULL DEFAULT 30,
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uq_clinic_service_code (code),
    CONSTRAINT chk_clinic_service_price CHECK (price > 0)
) ENGINE=InnoDB;

ALTER TABLE appointments
    ADD COLUMN service_id INT DEFAULT NULL AFTER receptionist_id,
    ADD COLUMN service_name_snapshot VARCHAR(150) DEFAULT NULL AFTER service_id,
    ADD COLUMN service_price_snapshot DECIMAL(10,2) DEFAULT NULL AFTER service_name_snapshot,
    MODIFY COLUMN specialization VARCHAR(40) DEFAULT NULL,
    MODIFY COLUMN status ENUM('PENDING','APPROVED_AWAITING_PAYMENT','CONFIRMED','DONE','CANCELLED','PENDING_RESCHEDULE') NOT NULL DEFAULT 'PENDING',
    ADD CONSTRAINT fk_appt_service FOREIGN KEY (service_id) REFERENCES clinic_services(id) ON DELETE SET NULL;

ALTER TABLE medicines ADD COLUMN reserved_stock INT NOT NULL DEFAULT 0 AFTER stock;

ALTER TABLE prescriptions
    MODIFY COLUMN status ENUM('PENDING','READY_FOR_PAYMENT','READY_FOR_PICKUP','DISPENSED','SKIPPED') NOT NULL DEFAULT 'PENDING';

CREATE TABLE payment_orders (
    id INT NOT NULL AUTO_INCREMENT,
    order_code VARCHAR(50) NOT NULL,
    patient_id INT NOT NULL,
    order_type ENUM('APPOINTMENT','PRESCRIPTION') NOT NULL,
    reference_id INT NOT NULL,
    description VARCHAR(180) NOT NULL,
    total_amount DECIMAL(10,2) NOT NULL,
    status ENUM('UNPAID','PAID','CANCELLED') NOT NULL DEFAULT 'UNPAID',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    paid_at TIMESTAMP NULL DEFAULT NULL,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uq_payment_order_code (order_code),
    UNIQUE KEY uq_payment_order_reference (order_type, reference_id),
    CONSTRAINT fk_payment_order_patient FOREIGN KEY (patient_id) REFERENCES users(id) ON DELETE RESTRICT,
    CONSTRAINT chk_payment_order_amount CHECK (total_amount > 0)
) ENGINE=InnoDB;

CREATE TABLE payment_order_items (
    id INT NOT NULL AUTO_INCREMENT,
    order_id INT NOT NULL,
    medicine_id INT DEFAULT NULL,
    item_name VARCHAR(150) NOT NULL,
    quantity INT NOT NULL DEFAULT 1,
    unit_price DECIMAL(10,2) NOT NULL,
    subtotal DECIMAL(10,2) NOT NULL,
    stock_reserved BOOLEAN NOT NULL DEFAULT FALSE,
    PRIMARY KEY (id),
    CONSTRAINT fk_payment_item_order FOREIGN KEY (order_id) REFERENCES payment_orders(id) ON DELETE CASCADE,
    CONSTRAINT fk_payment_item_medicine FOREIGN KEY (medicine_id) REFERENCES medicines(id) ON DELETE RESTRICT,
    CONSTRAINT chk_payment_item_quantity CHECK (quantity > 0)
) ENGINE=InnoDB;

CREATE TABLE payment_attempts (
    id INT NOT NULL AUTO_INCREMENT,
    order_id INT NOT NULL,
    gateway_order_id VARCHAR(50) NOT NULL,
    snap_token VARCHAR(120) DEFAULT NULL,
    redirect_url VARCHAR(500) DEFAULT NULL,
    status ENUM('CREATED','PENDING','PAID','FAILED','EXPIRED','CANCELLED') NOT NULL DEFAULT 'CREATED',
    gateway_transaction_id VARCHAR(100) DEFAULT NULL,
    payment_type VARCHAR(50) DEFAULT NULL,
    gross_amount DECIMAL(10,2) DEFAULT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    paid_at TIMESTAMP NULL DEFAULT NULL,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uq_gateway_order_id (gateway_order_id),
    CONSTRAINT fk_payment_attempt_order FOREIGN KEY (order_id) REFERENCES payment_orders(id) ON DELETE CASCADE
) ENGINE=InnoDB;
