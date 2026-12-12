package org.example.clinic.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class ChatRateLimitService {
    private static final Duration WINDOW = Duration.ofSeconds(60);
    private static final int MAX_TRACKED_USERS = 20_000;

    private final Clock clock;
    private final int requestsPerMinute;
    private final ConcurrentHashMap<Integer, ArrayDeque<Instant>> requests = new ConcurrentHashMap<>();

    public ChatRateLimitService(Clock clock,
                                @Value("${clinic.chat.rate-limit.per-minute:10}") int requestsPerMinute) {
        if (requestsPerMinute < 1) {
            throw new IllegalArgumentException("Chat rate limit must be positive.");
        }
        this.clock = clock;
        this.requestsPerMinute = requestsPerMinute;
    }

    public synchronized Decision acquire(Integer userId) {
        Instant now = clock.instant();
        evictExpiredUsers(now);
        if (userId == null) return new Decision(false, WINDOW.toSeconds());

        ArrayDeque<Instant> userRequests = requests.get(userId);
        if (userRequests == null) {
            if (requests.size() >= MAX_TRACKED_USERS) {
                return new Decision(false, WINDOW.toSeconds());
            }
            userRequests = new ArrayDeque<>();
            requests.put(userId, userRequests);
        }

        Instant cutoff = now.minus(WINDOW);
        while (!userRequests.isEmpty() && !userRequests.peekFirst().isAfter(cutoff)) {
            userRequests.removeFirst();
        }
        if (userRequests.size() >= requestsPerMinute) {
            Instant retryAt = userRequests.peekFirst().plus(WINDOW);
            long retryAfterSeconds = Math.max(1, (Duration.between(now, retryAt).toMillis() + 999) / 1000);
            return new Decision(false, retryAfterSeconds);
        }

        userRequests.addLast(now);
        return new Decision(true, 0);
    }

    private void evictExpiredUsers(Instant now) {
        Instant cutoff = now.minus(WINDOW);
        requests.entrySet().removeIf(entry -> {
            ArrayDeque<Instant> timestamps = entry.getValue();
            while (!timestamps.isEmpty() && !timestamps.peekFirst().isAfter(cutoff)) {
                timestamps.removeFirst();
            }
            return timestamps.isEmpty();
        });
    }

    public record Decision(boolean allowed, long retryAfterSeconds) {}
}
