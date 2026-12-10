package org.example.clinic.entity;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.time.LocalTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AppointmentSlot {
    private Integer id;
    private LocalDate slotDate;
    private LocalTime startTime;
    private LocalTime endTime;
    private Integer quota;
    private Integer bookedCount;
    private boolean active;

    public int getRemainingCount() {
        return Math.max(0, (quota == null ? 0 : quota) - (bookedCount == null ? 0 : bookedCount));
    }
}
