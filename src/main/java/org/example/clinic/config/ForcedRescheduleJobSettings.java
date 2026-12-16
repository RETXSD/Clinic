package org.example.clinic.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class ForcedRescheduleJobSettings {
    private final int graceMinutes;
    private final int autoCancelDays;
    private final long scanIntervalMillis;
    private final boolean enabled;

    public ForcedRescheduleJobSettings(
            @Value("${clinic.reschedule.grace-minutes:30}") int graceMinutes,
            @Value("${clinic.reschedule.auto-cancel-days:14}") int autoCancelDays,
            @Value("${clinic.reschedule.scan-interval-ms:300000}") long scanIntervalMillis,
            @Value("${clinic.reschedule.job-enabled:true}") boolean enabled) {
        if (graceMinutes < 0) {
            throw new IllegalArgumentException("clinic.reschedule.grace-minutes must be zero or greater.");
        }
        if (autoCancelDays < 1) {
            throw new IllegalArgumentException("clinic.reschedule.auto-cancel-days must be at least 1.");
        }
        if (scanIntervalMillis < 1) {
            throw new IllegalArgumentException("clinic.reschedule.scan-interval-ms must be at least 1.");
        }
        this.graceMinutes = graceMinutes;
        this.autoCancelDays = autoCancelDays;
        this.scanIntervalMillis = scanIntervalMillis;
        this.enabled = enabled;
    }

    public int graceMinutes() { return graceMinutes; }
    public int autoCancelDays() { return autoCancelDays; }
    public long scanIntervalMillis() { return scanIntervalMillis; }
    public boolean enabled() { return enabled; }
}
