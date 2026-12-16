package org.example.clinic.service;

import java.time.LocalDate;

public record DoctorDateKey(Integer doctorId, LocalDate date) {}
