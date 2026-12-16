package org.example.clinic.service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

public record RescheduleOfferView(Integer id, Integer appointmentId, Integer scheduleId,
                                  LocalDate date, LocalTime startTime, LocalTime endTime,
                                  Integer doctorId, String doctorName, LocalDateTime expiresAt) {
    public String displayTime() {
        return startTime + "–" + endTime;
    }
}
