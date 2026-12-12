package org.example.clinic.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class LoginAttemptService {
    private static final Duration FAILURE_WINDOW = Duration.ofMinutes(15);
    private static final int MAX_TRACKED_KEYS = 10_000;
    private static final int MAX_TRACKED_IPS = 10_000;

    private final Clock clock;
    private final int maxAttempts;
    private final int maxAttemptsPerIp;
    private final Duration lockDuration;
    private final ConcurrentHashMap<LoginKey, AttemptState> attempts = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, AttemptState> ipAttempts = new ConcurrentHashMap<>();

    public LoginAttemptService(Clock clock,
                               @Value("${clinic.security.login.max-attempts:5}") int maxAttempts,
                               @Value("${clinic.security.login.lock-minutes:15}") long lockMinutes,
                               @Value("${clinic.security.login.max-attempts-per-ip:30}") int maxAttemptsPerIp) {
        if (maxAttempts < 1 || maxAttemptsPerIp < 1 || lockMinutes < 1) {
            throw new IllegalArgumentException("Login lock settings must be positive.");
        }
        this.clock = clock;
        this.maxAttempts = maxAttempts;
        this.maxAttemptsPerIp = maxAttemptsPerIp;
        this.lockDuration = Duration.ofMinutes(lockMinutes);
    }

    public synchronized void recordFailure(String submittedEmail, String remoteAddress) {
        Instant now = clock.instant();
        LoginKey key = LoginKey.of(submittedEmail, remoteAddress);
        String ip = normalizeAddress(remoteAddress);
        removeExpiredKey(attempts, key, now);
        removeExpiredKey(ipAttempts, ip, now);
        recordFailure(ipAttempts, ip, now, maxAttemptsPerIp, MAX_TRACKED_IPS);
        recordFailure(attempts, key, now, maxAttempts, MAX_TRACKED_KEYS);
    }

    public synchronized boolean isLocked(String submittedEmail, String remoteAddress) {
        Instant now = clock.instant();
        LoginKey key = LoginKey.of(submittedEmail, remoteAddress);
        String ip = normalizeAddress(remoteAddress);
        boolean keyLocked = isLocked(attempts, key, now);
        boolean ipLocked = isLocked(ipAttempts, ip, now);
        return keyLocked || ipLocked;
    }

    public synchronized void loginSucceeded(String submittedEmail, String remoteAddress) {
        removeExpiredKey(ipAttempts, normalizeAddress(remoteAddress), clock.instant());
        attempts.remove(LoginKey.of(submittedEmail, remoteAddress));
    }

    public synchronized void evictExpiredEntries() {
        Instant now = clock.instant();
        evictExpiredEntries(attempts, now);
        evictExpiredEntries(ipAttempts, now);
    }

    synchronized int trackedKeyCount() {
        return attempts.size();
    }

    private <K> void recordFailure(ConcurrentHashMap<K, AttemptState> states, K key,
                                   Instant now, int limit, int maxEntries) {
        AttemptState state = states.get(key);
        if (state != null && state.lockedUntil != null && now.isBefore(state.lockedUntil)) return;
        if (state == null) {
            makeRoomIfFull(states, now, maxEntries);
            state = new AttemptState();
            states.put(key, state);
        }

        Instant cutoff = now.minus(FAILURE_WINDOW);
        while (!state.failures.isEmpty() && !state.failures.peekFirst().isAfter(cutoff)) {
            state.failures.removeFirst();
        }
        state.failures.addLast(now);
        if (state.failures.size() >= limit) {
            state.failures.clear();
            state.lockedUntil = now.plus(lockDuration);
            state.expiresAt = state.lockedUntil;
        } else {
            state.expiresAt = now.plus(FAILURE_WINDOW);
        }
    }

    private <K> boolean isLocked(ConcurrentHashMap<K, AttemptState> states, K key, Instant now) {
        removeExpiredKey(states, key, now);
        AttemptState state = states.get(key);
        return state != null && state.lockedUntil != null;
    }

    private <K> void makeRoomIfFull(ConcurrentHashMap<K, AttemptState> states, Instant now, int maxEntries) {
        if (states.size() < maxEntries) return;

        K victimKey = null;
        AttemptState victimState = null;
        for (Map.Entry<K, AttemptState> entry : states.entrySet()) {
            AttemptState candidate = entry.getValue();
            boolean candidateLocked = candidate.lockedUntil != null && now.isBefore(candidate.lockedUntil);
            boolean victimLocked = victimState != null
                    && victimState.lockedUntil != null && now.isBefore(victimState.lockedUntil);
            if (victimState == null
                    || (victimLocked && !candidateLocked)
                    || (victimLocked == candidateLocked && candidate.expiresAt.isBefore(victimState.expiresAt))) {
                victimKey = entry.getKey();
                victimState = candidate;
            }
        }
        if (victimKey != null) states.remove(victimKey, victimState);
    }

    private <K> void removeExpiredKey(ConcurrentHashMap<K, AttemptState> states, K key, Instant now) {
        AttemptState state = states.get(key);
        if (state != null && !now.isBefore(state.expiresAt)) states.remove(key, state);
    }

    private <K> void evictExpiredEntries(ConcurrentHashMap<K, AttemptState> states, Instant now) {
        states.entrySet().removeIf(entry -> !now.isBefore(entry.getValue().expiresAt));
    }

    private static String normalizeAddress(String remoteAddress) {
        return remoteAddress == null ? "" : remoteAddress;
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
