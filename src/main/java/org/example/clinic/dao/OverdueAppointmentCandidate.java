package org.example.clinic.dao;

import java.time.LocalDate;
import java.time.LocalTime;

public record OverdueAppointmentCandidate(Integer appointmentId, Integer doctorId, LocalDate date,
                                          LocalTime startTime, LocalTime endTime, boolean queueDone) {}
