package org.example.clinic.service;

import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;

class ChatRateLimitServiceTest {
    @Test
    void saturationAdmitsNewUserAndEvictsUserWithOldestNewestRequest() {
        MutableClock clock = new MutableClock(Instant.parse("2026-12-11T00:00:00Z"));
        ChatRateLimitService service = new ChatRateLimitService(clock, 2);

        assertThat(service.acquire(0).allowed()).isTrue(); // oldest first request
        clock.advanceNanos(1);
        assertThat(service.acquire(1).allowed()).isTrue();
        clock.advanceNanos(1);
        assertThat(service.acquire(1).allowed()).isTrue(); // user 1's newest request is still old

        for (int userId = 2; userId < 20_000; userId++) {
            clock.advanceNanos(1);
            assertThat(service.acquire(userId).allowed()).isTrue();
        }
        clock.advanceNanos(1);
        assertThat(service.acquire(0).allowed()).isTrue(); // user 0's newest request is now newest

        clock.advanceNanos(1);
        assertThat(service.acquire(20_000).allowed()).isTrue(); // full map evicts user 1

        clock.advanceNanos(1);
        assertThat(service.acquire(1).allowed()).isTrue();
        assertThat(service.acquire(0).allowed()).isFalse();
    }

    private static final class MutableClock extends Clock {
        private Instant instant;

        private MutableClock(Instant instant) {
            this.instant = instant;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return instant;
        }

        private void advanceNanos(long nanos) {
            instant = instant.plusNanos(nanos);
        }
    }
}
