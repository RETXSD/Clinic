package org.example.clinic.config;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AppointmentRescheduleSettingsTest {
    @Test
    void acceptsMinimumAndDefaultValues() {
        assertThat(new AppointmentRescheduleSettings(1, 0).maxPatientChanges()).isOne();
        assertThat(new AppointmentRescheduleSettings(2, 2).cutoffHours()).isEqualTo(2);
    }

    @Test
    void rejectsInvalidLimitsAtStartup() {
        assertThatThrownBy(() -> new AppointmentRescheduleSettings(0, 0))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("clinic.reschedule.max-patient-changes must be between 1 and 255.");
        assertThatThrownBy(() -> new AppointmentRescheduleSettings(256, 0))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("clinic.reschedule.max-patient-changes must be between 1 and 255.");
        assertThatThrownBy(() -> new AppointmentRescheduleSettings(1, -1))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("clinic.reschedule.cutoff-hours must be zero or greater.");
    }
}
