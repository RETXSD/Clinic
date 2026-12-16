package org.example.clinic.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class AppointmentRescheduleSettings {
    private final int maxPatientChanges;
    private final int cutoffHours;

    public AppointmentRescheduleSettings(
            @Value("${clinic.reschedule.max-patient-changes:2}") int maxPatientChanges,
            @Value("${clinic.reschedule.cutoff-hours:2}") int cutoffHours) {
        if (maxPatientChanges < 1 || maxPatientChanges > 255) {
            throw new IllegalArgumentException("clinic.reschedule.max-patient-changes must be between 1 and 255.");
        }
        if (cutoffHours < 0) {
            throw new IllegalArgumentException("clinic.reschedule.cutoff-hours must be zero or greater.");
        }
        this.maxPatientChanges = maxPatientChanges;
        this.cutoffHours = cutoffHours;
    }

    public int maxPatientChanges() {
        return maxPatientChanges;
    }

    public int cutoffHours() {
        return cutoffHours;
    }
}
