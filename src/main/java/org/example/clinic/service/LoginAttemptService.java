package org.example.clinic.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Locale;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class LoginAttemptService {
    private static final Duration FAILURE_WINDOW = Duration.ofMinutes(15);
    private static final int MAX_TRACKED_KEYS = 10_000;

    private final Clock clock;
    private final int maxAttempts;
    private final Duration lockDuration;
    private final ConcurrentHashMap<LoginKey, AttemptState> attempts = new ConcurrentHashMap<>();

    public LoginAttemptService(Clock clock,
                               @Value("${clinic.security.login.max-attempts:5}") int maxAttempts,
                               @Value("${clinic.security.login.lock-minutes:15}") long lockMinutes) {
        if (maxAttempts < 1 || lockMinutes < 1) {
            throw new IllegalArgumentException("Login lock settings must be positive.");
        }
        this.clock = clock;
        this.maxAttempts = maxAttempts;
        this.lockDuration = Duration.ofMinutes(lockMinutes);
    }

    public synchronized void recordFailure(String submittedEmail, String remoteAddress) {
        Instant now = clock.instant();
        evictExpiredEntries(now);
        LoginKey key = LoginKey.of(submittedEmail, remoteAddress);
        AttemptState state = attempts.get(key);
        if (state != null && state.lockedUntil != null && now.isBefore(state.lockedUntil)) return;
        if (state == null) {
            if (attempts.size() >= MAX_TRACKED_KEYS) return;
            state = new AttemptState();
            attempts.put(key, state);
        }

        Instant cutoff = now.minus(FAILURE_WINDOW);
        while (!state.failures.isEmpty() && !state.failures.peekFirst().isAfter(cutoff)) {
            state.failures.removeFirst();
        }
        state.failures.addLast(now);
        if (state.failures.size() >= maxAttempts) {
            state.failures.clear();
            state.lockedUntil = now.plus(lockDuration);
            state.expiresAt = state.lockedUntil;
        } else {
            state.expiresAt = now.plus(FAILURE_WINDOW);
        }
    }

    public synchronized boolean isLocked(String submittedEmail, String remoteAddress) {
        Instant now = clock.instant();
        evictExpiredEntries(now);
        LoginKey key = LoginKey.of(submittedEmail, remoteAddress);
        AttemptState state = attempts.get(key);
        if (state != null) return state.lockedUntil != null;
        // Fail closed for new keys if the bounded map is saturated.
        return attempts.size() >= MAX_TRACKED_KEYS;
    }

    public synchronized void loginSucceeded(String submittedEmail, String remoteAddress) {
        evictExpiredEntries(clock.instant());
        attempts.remove(LoginKey.of(submittedEmail, remoteAddress));
    }

    public synchronized void evictExpiredEntries() {
        evictExpiredEntries(clock.instant());
    }

    synchronized int trackedKeyCount() {
        return attempts.size();
    }

    private void evictExpiredEntries(Instant now) {
        attempts.entrySet().removeIf(entry -> !now.isBefore(entry.getValue().expiresAt));
    }

    private record LoginKey(String normalizedEmail, String remoteAddress) {
        private static LoginKey of(String email, String remoteAddress) {
            String normalizedEmail = email == null ? "" : email.strip().toLowerCase(Locale.ROOT);
            return new LoginKey(normalizedEmail, remoteAddress == null ? "" : remoteAddress);
        }
    }

    private static final class AttemptState {
        private final ArrayDeque<Instant> failures = new ArrayDeque<>();
        private Instant lockedUntil;
        private Instant expiresAt;
    }
}
