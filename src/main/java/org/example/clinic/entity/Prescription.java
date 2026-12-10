package org.example.clinic.entity;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class Prescription {
    private Integer id;
    private Integer medicalRecordId;
    private PrescriptionStatus status;
    private Integer processedBy;       // receptionist user id, nullable
    private LocalDateTime processedAt; // nullable

    // Transient — items loaded by service layer
    private List<PrescriptionItem> items;
    private MedicalRecord medicalRecord;
    private String patientName;
    private java.time.LocalDate appointmentDate;
    private PaymentOrder paymentOrder;
}
