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
public class Queue {
    private Integer id;
    private Integer appointmentId;
    private Integer doctorId;
    private LocalDate queueDate;
    private Integer queueNumber;
    private LocalDateTime calledAt;  // nullable
    private QueueStatus status;

    // Transient join fields
    private String patientName;
    private String doctorName;
}
