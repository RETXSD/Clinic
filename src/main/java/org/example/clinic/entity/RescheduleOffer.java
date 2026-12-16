package org.example.clinic.entity;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RescheduleOffer {
    private Integer id;
    private Integer appointmentId;
    private Integer scheduleId;
    private LocalDate offerDate;
    private RescheduleOfferStatus status;
    private LocalDateTime createdAt;
    private LocalDateTime expiresAt;
}
