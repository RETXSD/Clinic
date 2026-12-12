package org.example.clinic.service;

import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;

import static org.assertj.core.api.Assertions.assertThat;

class LoginAttemptServiceTest {
    private static final String EMAIL = "patient@example.com";
    private static final String IP = "203.0.113.10";

    @Test
    void locksOnTheFifthFailure() {
        MutableClock clock = new MutableClock(Instant.parse("2026-12-11T00:00:00Z"));
        LoginAttemptService service = service(clock);

        for (int attempt = 1; attempt < 5; attempt++) {
            service.recordFailure(EMAIL, IP);
            assertThat(service.isLocked(EMAIL, IP)).isFalse();
        }

        service.recordFailure(EMAIL, IP);

        assertThat(service.isLocked(EMAIL, IP)).isTrue();
    }

    @Test
    void unlocksAfterTheConfiguredLockWindow() {
        MutableClock clock = new MutableClock(Instant.parse("2026-12-11T00:00:00Z"));
        LoginAttemptService service = service(clock);
        failFiveTimes(service);

        clock.advance(Duration.ofMinutes(15));

        assertThat(service.isLocked(EMAIL, IP)).isFalse();
        assertThat(service.trackedKeyCount()).isZero();
    }

    @Test
    void successfulLoginClearsPreviousFailures() {
        LoginAttemptService service = service(new MutableClock(Instant.parse("2026-12-11T00:00:00Z")));
        for (int i = 0; i < 4; i++) service.recordFailure(EMAIL, IP);

        service.loginSucceeded("  PATIENT@example.com ", IP);
        for (int i = 0; i < 4; i++) service.recordFailure(EMAIL, IP);

        assertThat(service.isLocked(EMAIL, IP)).isFalse();
        service.recordFailure(EMAIL, IP);
        assertThat(service.isLocked(EMAIL, IP)).isTrue();
    }

    @Test
    void differentEmailAndIpKeysAreIndependent() {
        LoginAttemptService service = service(new MutableClock(Instant.parse("2026-12-11T00:00:00Z")));
        failFiveTimes(service);

        assertThat(service.isLocked(EMAIL, "203.0.113.11")).isFalse();
        assertThat(service.isLocked("other@example.com", IP)).isFalse();
    }

    @Test
    void expiredFailureEntriesAreEvicted() {
        MutableClock clock = new MutableClock(Instant.parse("2026-12-11T00:00:00Z"));
        LoginAttemptService service = service(clock);
        service.recordFailure(EMAIL, IP);
        assertThat(service.trackedKeyCount()).isEqualTo(1);

        clock.advance(Duration.ofMinutes(15));
        service.evictExpiredEntries();

        assertThat(service.trackedKeyCount()).isZero();
    }

    @Test
    void attemptsOutsideTheRollingFailureWindowDoNotAccumulate() {
        MutableClock clock = new MutableClock(Instant.parse("2026-12-11T00:00:00Z"));
        LoginAttemptService service = service(clock);
        for (int i = 0; i < 4; i++) {
            service.recordFailure(EMAIL, IP);
            clock.advance(Duration.ofMinutes(5));
        }

        service.recordFailure(EMAIL, IP);

        assertThat(service.isLocked(EMAIL, IP)).isFalse();
    }

    private LoginAttemptService service(Clock clock) {
        return new LoginAttemptService(clock, 5, 15);
    }

    private void failFiveTimes(LoginAttemptService service) {
        for (int i = 0; i < 5; i++) service.recordFailure(EMAIL, IP);
    }

    private static final class MutableClock extends Clock {
        private Instant instant;

        private MutableClock(Instant instant) {
            this.instant = instant;
        }

        @Override
        public ZoneId getZone() {
            return ZoneId.of("UTC");
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return instant;
        }

        private void advance(Duration duration) {
            instant = instant.plus(duration);
        }
    }
}
