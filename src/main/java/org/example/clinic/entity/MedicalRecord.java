package org.example.clinic.entity;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class MedicalRecord {
    private Integer id;
    private Integer appointmentId;
    private Integer doctorId;
    private String complaint;
    private String diagnosis;
    private String notes;
    private LocalDateTime createdAt;

    // Transient join fields
    private String doctorName;
    private String patientName;
    private Prescription prescription;
}
