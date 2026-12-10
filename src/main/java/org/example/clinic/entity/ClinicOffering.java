package org.example.clinic.entity;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ClinicOffering {
    private Integer id;
    private String code;
    private String name;
    private AppointmentType type;
    private Specialization specialization;
    private String description;
    private BigDecimal price;
    private Integer durationMinutes;
    private boolean active;

    public String getTypeLabel() {
        return type == AppointmentType.MCU ? "MCU" : "Consultation";
    }
}
