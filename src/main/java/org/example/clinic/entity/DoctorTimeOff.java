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
public class DoctorTimeOff {
    private Integer id;
    private Integer doctorId;
    private LocalDate dateFrom;
    private LocalDate dateTo;
    private String reason;
    private LocalDateTime createdAt;
}
