package org.example.clinic.config;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ForcedRescheduleJobSettingsTest {
    @Test
    void acceptsGraceZeroAndPositiveAutoCancelDays() {
        assertThatCode(() -> new ForcedRescheduleJobSettings(0, 1, 300_000, true))
                .doesNotThrowAnyException();
    }

    @Test
    void rejectsNegativeGrace() {
        assertThatThrownBy(() -> new ForcedRescheduleJobSettings(-1, 14, 300_000, true))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("grace-minutes");
    }

    @Test
    void rejectsAutoCancelDaysBelowOne() {
        assertThatThrownBy(() -> new ForcedRescheduleJobSettings(30, 0, 300_000, true))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("auto-cancel-days");
    }
}
