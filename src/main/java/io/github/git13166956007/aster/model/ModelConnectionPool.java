package io.github.git13166956007.aster.model;

import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

/**
 * Per-model concurrent-request limiter with sliding-window rate limiting.
 * Each model gets a configurable semaphore for concurrency and a simple
 * token-bucket for rate limiting.
 */
public final class ModelConnectionPool {
    private final Map<String, Semaphore> concurrency = new ConcurrentHashMap<>();
    private final Map<String, TokenBucket> rateLimiters = new ConcurrentHashMap<>();
    private final int defaultMaxConcurrent;
    private final int defaultMaxPerMinute;

    public ModelConnectionPool(int defaultMaxConcurrent, int defaultMaxPerMinute) {
        this.defaultMaxConcurrent = defaultMaxConcurrent;
        this.defaultMaxPerMinute = defaultMaxPerMinute;
    }

    public void configureModel(String modelId, int maxConcurrent, int maxPerMinute) {
        concurrency.put(modelId, new Semaphore(maxConcurrent));
        rateLimiters.put(modelId, new TokenBucket(maxPerMinute, 60));
    }

    private Semaphore semaphore(String modelId) {
        return concurrency.computeIfAbsent(modelId, k -> new Semaphore(defaultMaxConcurrent));
    }

    private TokenBucket bucket(String modelId) {
        return rateLimiters.computeIfAbsent(modelId, k -> new TokenBucket(defaultMaxPerMinute, 60));
    }

    /** Acquires a concurrency slot, blocking until available or timeout. */
    public boolean tryAcquire(String modelId, long timeoutMs) throws InterruptedException {
        return semaphore(modelId).tryAcquire(timeoutMs, TimeUnit.MILLISECONDS);
    }

    /** Acquires both a concurrency slot and a rate-limit token. */
    public boolean tryAcquireRateLimited(String modelId, long timeoutMs) throws InterruptedException {
        if (!bucket(modelId).tryConsume()) return false;
        return tryAcquire(modelId, timeoutMs);
    }

    public void release(String modelId) {
        semaphore(modelId).release();
    }

    public int activeCount(String modelId) {
        Semaphore s = concurrency.get(modelId);
        return s == null ? 0 : s.availablePermits();
    }

    private static final class TokenBucket {
        private final int capacity;
        private final double refillRate;
        private double tokens;
        private long lastRefill;

        TokenBucket(int capacity, int windowSeconds) {
            this.capacity = Math.max(1, capacity);
            this.refillRate = (double) capacity / windowSeconds;
            this.tokens = capacity;
            this.lastRefill = System.nanoTime();
        }

        synchronized boolean tryConsume() {
            refill();
            if (tokens >= 1.0) { tokens -= 1.0; return true; }
            return false;
        }

        private void refill() {
            long now = System.nanoTime();
            double elapsed = (now - lastRefill) / 1_000_000_000.0;
            tokens = Math.min(capacity, tokens + elapsed * refillRate);
            lastRefill = now;
        }
    }
}
