package org.example.clinic.config;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AppointmentCancellationSettingsTest {
    @Test
    void acceptsZeroAndPositiveCutoffHours() {
        assertThat(new AppointmentCancellationSettings(0).cutoffHours()).isZero();
        assertThat(new AppointmentCancellationSettings(2).cutoffHours()).isEqualTo(2);
    }

    @Test
    void rejectsNegativeCutoffAtStartup() {
        assertThatThrownBy(() -> new AppointmentCancellationSettings(-1))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("clinic.cancel.cutoff-hours must be zero or greater.");
    }
}
