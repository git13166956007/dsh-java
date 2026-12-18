package io.github.git13166956007.aster.security;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Tracks short-lived authentication failures by client address. */
public final class LoginRateLimiter {
    private static final int MAX_CLIENTS = 10000;

    private final int maxFailures;
    private final Duration failureWindow;
    private final Duration blockDuration;
    private final Map<String, State> clients = new ConcurrentHashMap<String, State>();

    public LoginRateLimiter(int maxFailures, Duration failureWindow, Duration blockDuration) {
        if (maxFailures <= 0) throw new IllegalArgumentException("maxFailures must be positive");
        this.maxFailures = maxFailures;
        this.failureWindow = failureWindow;
        this.blockDuration = blockDuration;
    }

    public boolean allowed(String clientKey) {
        return retryAfterSeconds(clientKey) == 0;
    }

    public long retryAfterSeconds(String clientKey) {
        State state = clients.get(clientKey);
        if (state == null) return 0;
        Instant now = Instant.now();
        if (state.blockedUntil == null || state.blockedUntil.isBefore(now)) return 0;
        return Math.max(1, Duration.between(now, state.blockedUntil).toSeconds());
    }

    public void recordSuccess(String clientKey) {
        clients.remove(clientKey);
    }

    public void recordFailure(String clientKey) {
        if (clientKey == null || clientKey.isBlank()) return;
        evictExpired();
        State state = clients.compute(clientKey, (key, current) -> {
            Instant now = Instant.now();
            boolean expired = current == null || current.windowStart.plus(failureWindow).isBefore(now);
            int failures = expired ? 1 : current.failures + 1;
            Instant blockedUntil = failures >= maxFailures
                    ? now.plus(blockDuration)
                    : (current == null ? null : current.blockedUntil);
            return new State(expired ? now : current.windowStart, failures, blockedUntil);
        });
        if (clients.size() > MAX_CLIENTS) {
            clients.keySet().stream()
                    .limit(clients.size() - MAX_CLIENTS)
                    .forEach(clients::remove);
        }
    }

    private void evictExpired() {
        Instant now = Instant.now();
        clients.entrySet().removeIf(entry -> {
            State state = entry.getValue();
            boolean blockExpired = state.blockedUntil == null || state.blockedUntil.isBefore(now);
            return blockExpired && state.windowStart.plus(failureWindow).isBefore(now);
        });
    }

    private static final class State {
        private final Instant windowStart;
        private final int failures;
        private final Instant blockedUntil;

        private State(Instant windowStart, int failures, Instant blockedUntil) {
            this.windowStart = windowStart;
            this.failures = failures;
            this.blockedUntil = blockedUntil;
        }
    }
}
