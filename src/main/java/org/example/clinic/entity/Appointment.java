package org.example.clinic.entity;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class Appointment {
    private Integer id;
    private Integer patientId;
    private Integer doctorId;           // nullable
    private Integer receptionistId;     // nullable
    private Integer serviceId;          // nullable for legacy appointments
    private String serviceNameSnapshot;
    private java.math.BigDecimal servicePriceSnapshot;
    private AppointmentType type;
    private Specialization specialization; // nullable
    private LocalDate date;
    private LocalTime time;
    private Integer slotId;
    private LocalTime slotStartTime;
    private LocalTime slotEndTime;
    private AppointmentStatus status;
    private String notes;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    // Transient / join fields (populated by service layer for display)
    private String patientName;
    private String doctorName;
    private PaymentOrder paymentOrder;

    public String getDisplayTime() {
        if (slotStartTime != null && slotEndTime != null) {
            return slotStartTime + "–" + slotEndTime;
        }
        return time == null ? "—" : time.toString();
    }

    public String getDisplayStatus() {
        if (status == AppointmentStatus.APPROVED_AWAITING_PAYMENT) return "AWAITING_PAYMENT";
        return status == null ? "—" : status.name();
    }
}
