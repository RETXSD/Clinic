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

    @Test
    void saturationEvictsTheEarliestExpiringKeyAndDoesNotLockNewKeys() {
        MutableClock clock = new MutableClock(Instant.parse("2026-12-11T00:00:00Z"));
        LoginAttemptService service = service(clock, 5, 20_000);
        String earliestEmail = "earliest@example.com";
        service.recordFailure(earliestEmail, IP);
        clock.advance(Duration.ofSeconds(1));

        for (int i = 1; i < 10_000; i++) {
            service.recordFailure("user" + i + "@example.com", IP);
        }
        assertThat(service.trackedKeyCount()).isEqualTo(10_000);

        assertThat(service.isLocked("new@example.com", IP)).isFalse();
        service.recordFailure("new@example.com", IP);
        for (int i = 0; i < 4; i++) service.recordFailure(earliestEmail, IP);

        // The first key's existing failure was evicted, so four new failures do not lock it.
        assertThat(service.isLocked(earliestEmail, IP)).isFalse();
        assertThat(service.trackedKeyCount()).isEqualTo(10_000);
    }

    @Test
    void thirtiethFailureAcrossDifferentEmailsLocksOnlyThatIp() {
        LoginAttemptService service = service(
                new MutableClock(Instant.parse("2026-12-11T00:00:00Z")), 100, 30);

        for (int i = 1; i < 30; i++) {
            service.recordFailure("person" + i + "@example.com", IP);
        }
        assertThat(service.isLocked("another@example.com", IP)).isFalse();

        service.recordFailure("person30@example.com", IP);

        assertThat(service.isLocked("another@example.com", IP)).isTrue();
        assertThat(service.isLocked("another@example.com", "203.0.113.11")).isFalse();
    }

    @Test
    void successfulLoginDoesNotResetThePerIpCounter() {
        LoginAttemptService service = service(
                new MutableClock(Instant.parse("2026-12-11T00:00:00Z")), 100, 30);
        for (int i = 1; i < 30; i++) {
            service.recordFailure("person" + i + "@example.com", IP);
        }

        service.loginSucceeded("valid-account@example.com", IP);
        service.recordFailure("person30@example.com", IP);

        assertThat(service.isLocked("valid-account@example.com", IP)).isTrue();
    }

    private LoginAttemptService service(Clock clock) {
        return service(clock, 5, 30);
    }

    private LoginAttemptService service(Clock clock, int maxAttempts, int maxAttemptsPerIp) {
        return new LoginAttemptService(clock, maxAttempts, 15, maxAttemptsPerIp);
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
