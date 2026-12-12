package org.example.clinic.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Map;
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
        if (userId == null) return new Decision(false, WINDOW.toSeconds());

        ArrayDeque<Instant> userRequests = requests.get(userId);
        if (userRequests != null) {
            pruneExpiredRequests(userRequests, now);
            if (userRequests.isEmpty()) {
                requests.remove(userId, userRequests);
                userRequests = null;
            }
        }
        if (userRequests == null) {
            if (requests.size() >= MAX_TRACKED_USERS) {
                evictExpiredUsers(now);
                if (requests.size() >= MAX_TRACKED_USERS) evictOldestUser();
            }
            userRequests = new ArrayDeque<>();
            requests.put(userId, userRequests);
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
        requests.entrySet().removeIf(entry -> {
            ArrayDeque<Instant> timestamps = entry.getValue();
            pruneExpiredRequests(timestamps, now);
            return timestamps.isEmpty();
        });
    }

    private void evictOldestUser() {
        Integer oldestUserId = null;
        ArrayDeque<Instant> oldestRequests = null;
        for (Map.Entry<Integer, ArrayDeque<Instant>> entry : requests.entrySet()) {
            ArrayDeque<Instant> candidate = entry.getValue();
            if (oldestRequests == null || candidate.peekLast().isBefore(oldestRequests.peekLast())) {
                oldestUserId = entry.getKey();
                oldestRequests = candidate;
            }
        }
        if (oldestUserId != null) requests.remove(oldestUserId, oldestRequests);
    }

    private void pruneExpiredRequests(ArrayDeque<Instant> timestamps, Instant now) {
        Instant cutoff = now.minus(WINDOW);
        while (!timestamps.isEmpty() && !timestamps.peekFirst().isAfter(cutoff)) {
            timestamps.removeFirst();
        }
    }

    public record Decision(boolean allowed, long retryAfterSeconds) {}
}
