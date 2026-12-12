package org.example.clinic.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;

@Component
public class ClinicTime {
    private final Clock clock;
    private final ZoneId zoneId;

    public ClinicTime(Clock clock, @Value("${clinic.timezone:Asia/Jakarta}") String timezone) {
        this.clock = clock;
        this.zoneId = ZoneId.of(timezone);
    }

    public LocalDate today() {
        return LocalDate.now(clock.withZone(zoneId));
    }

    public LocalTime now() {
        return LocalTime.now(clock.withZone(zoneId));
    }

    public LocalDateTime nowDateTime() {
        return LocalDateTime.now(clock.withZone(zoneId));
    }
}
