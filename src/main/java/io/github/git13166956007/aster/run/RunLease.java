package io.github.git13166956007.aster.run;

import java.time.Instant;
import java.util.UUID;

/**
 * A time-bounded claim to execute a Run on a specific worker instance.
 * Each instance generates its own owner ID on startup.
 * The lease token acts as a fencing token — only the holder may transition the Run.
 */
public record RunLease(String runId, String ownerId, String leaseToken, Instant expiresAt) {
    public RunLease {
        if (runId == null || runId.isBlank()) throw new IllegalArgumentException("runId must not be blank");
        if (ownerId == null || ownerId.isBlank()) throw new IllegalArgumentException("ownerId must not be blank");
        if (leaseToken == null || leaseToken.isBlank()) throw new IllegalArgumentException("leaseToken must not be blank");
        if (expiresAt == null) throw new IllegalArgumentException("expiresAt must not be null");
    }

    public static RunLease claim(String runId, String ownerId, int leaseDurationSeconds) {
        return new RunLease(runId, ownerId, UUID.randomUUID().toString(),
                Instant.now().plusSeconds(leaseDurationSeconds));
    }

    public RunLease renew(int leaseDurationSeconds) {
        return new RunLease(runId, ownerId, leaseToken, Instant.now().plusSeconds(leaseDurationSeconds));
    }

    public boolean expired() {
        return Instant.now().isAfter(expiresAt);
    }
}
