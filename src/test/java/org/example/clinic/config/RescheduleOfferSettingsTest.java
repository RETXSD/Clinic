package org.example.clinic.config;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RescheduleOfferSettingsTest {
    @Test
    void acceptsPositiveValidityAndRejectsZero() {
        assertThat(new RescheduleOfferSettings(48).offerValidHours()).isEqualTo(48);
        assertThatThrownBy(() -> new RescheduleOfferSettings(0))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("clinic.reschedule.offer-valid-hours must be at least 1.");
    }
}
