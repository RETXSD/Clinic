package org.example.clinic.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class AppointmentCancellationSettings {
    private final int cutoffHours;

    public AppointmentCancellationSettings(@Value("${clinic.cancel.cutoff-hours:2}") int cutoffHours) {
        if (cutoffHours < 0) {
            throw new IllegalArgumentException("clinic.cancel.cutoff-hours must be zero or greater.");
        }
        this.cutoffHours = cutoffHours;
    }

    public int cutoffHours() {
        return cutoffHours;
    }
}
