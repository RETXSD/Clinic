package org.example.clinic.service;

import org.example.clinic.config.ClinicTime;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;

class ClinicTimeTest {
    @Test
    void derivesClinicDateAndTimeFromConfiguredTimezone() {
        Clock clock = Clock.fixed(Instant.parse("2026-12-12T17:30:00Z"), ZoneOffset.UTC);
        ClinicTime clinicTime = new ClinicTime(clock, "Asia/Jakarta");

        assertThat(clinicTime.today()).isEqualTo(LocalDate.of(2026, 12, 13));
        assertThat(clinicTime.now()).isEqualTo(LocalTime.of(0, 30));
        assertThat(clinicTime.nowDateTime()).isEqualTo(LocalDateTime.of(2026, 12, 13, 0, 30));
    }
}
