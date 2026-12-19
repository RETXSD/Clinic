-- Migration 012: record safe, metadata-only Midtrans callback audit rows.
-- Run once after migration 011, and back up the database first.

USE clinic;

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
