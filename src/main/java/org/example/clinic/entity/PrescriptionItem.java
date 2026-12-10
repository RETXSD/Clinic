package org.example.clinic.entity;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PrescriptionItem {
    private Integer id;
    private Integer prescriptionId;
    private Integer medicineId;
    private Integer quantity;
    private String dosageInstructions; // e.g. "3x1 after meals"

    // Transient join field
    private String medicineName;
    private String medicineUnit;
}
