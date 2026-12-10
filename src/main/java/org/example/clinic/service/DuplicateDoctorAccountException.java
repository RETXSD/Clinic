package org.example.clinic.service;

public class DuplicateDoctorAccountException extends RuntimeException {
    public DuplicateDoctorAccountException(Throwable cause) {
        super(cause);
    }
}
