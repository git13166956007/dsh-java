package io.github.git13166956007.aster.security;

import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Per-tenant API rate limiter using a simple sliding window.
 * Limits total requests per tenant per window.
 */
public final class ApiRateLimiter {
    private final int maxRequests;
    private final int windowSeconds;
    private final Map<String, Window> windows = new ConcurrentHashMap<>();

    public ApiRateLimiter(int maxRequests, int windowSeconds) {
        this.maxRequests = maxRequests;
        this.windowSeconds = windowSeconds;
    }

    public boolean tryAcquire(String tenantId) {
        Window w = windows.compute(tenantId, (k, v) -> {
            Instant now = Instant.now();
            if (v == null || now.isAfter(v.windowStart.plusSeconds(windowSeconds))) {
                return new Window(now, 1);
            }
            return new Window(v.windowStart, v.count + 1);
        });
        return w.count <= maxRequests;
    }

    public long retryAfterSeconds(String tenantId) {
        Window w = windows.get(tenantId);
        if (w == null || w.count <= maxRequests) return 0;
        return Math.max(1, windowSeconds - java.time.Duration.between(w.windowStart, Instant.now()).getSeconds());
    }

    private record Window(Instant windowStart, int count) {}
}
