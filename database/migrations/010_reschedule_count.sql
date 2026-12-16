-- Migration 010: count patient initiated appointment reschedules.
-- Run once after migration 009, and back up the database first.

USE clinic;

ALTER TABLE appointments
    ADD COLUMN reschedule_count TINYINT UNSIGNED NOT NULL DEFAULT 0 AFTER seat_no;
