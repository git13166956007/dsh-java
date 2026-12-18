package io.github.git13166956007.aster.run;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import io.github.git13166956007.aster.security.TenantContext;

/**
 * Extends MariaDbRunStore with distributed execution primitives:
 * owner, lease token, heartbeat, and fencing-token-gated status transitions.
 *
 * <p>RunRows with status RUNNING and expired leases are eligible for takeover
 * by any instance; the new owner must atomically claim (CAS old owner → new owner)
 * before continuing execution.</p>
 */
public final class DistributedRunStore extends MariaDbRunStore {
    private final String ownerId;
    private final int leaseDurationSeconds;

    public DistributedRunStore(String jdbcUrl, String username, String password,
                               String ownerId, int leaseDurationSeconds) {
        super(jdbcUrl, username, password);
        this.ownerId = ownerId;
        this.leaseDurationSeconds = Math.max(5, Math.min(3600, leaseDurationSeconds));
        ensureDistributedSchema();
    }

    // ── Lease management ──────────────────────────────────────────────

    /**
     * Atomically claims a RUNNING run whose lease has expired or is unowned.
     * Returns the lease on success, null if another instance claimed it first or the status changed.
     */
    public RunLease tryClaim(String runId) throws SQLException {
        RunLease newLease = RunLease.claim(runId, ownerId, leaseDurationSeconds);
        try (Connection connection = connection();
             PreparedStatement statement = connection.prepareStatement(
                     "UPDATE aster_run SET owner_id=?, lease_token=?, lease_expires_at=? "
                             + "WHERE id=? AND tenant_id=? AND status=? "
                             + "AND (owner_id IS NULL OR lease_expires_at IS NULL OR lease_expires_at < ?)")) {
            statement.setString(1, newLease.ownerId());
            statement.setString(2, newLease.leaseToken());
            statement.setTimestamp(3, Timestamp.from(newLease.expiresAt()));
            statement.setString(4, runId);
            statement.setString(5, TenantContext.get());
            statement.setString(6, RunStatus.RUNNING.value());
            statement.setTimestamp(7, Timestamp.from(Instant.now()));
            int claimed = statement.executeUpdate();
            return claimed == 1 ? newLease : null;
        }
    }

    /** Renews a lease, ensuring the caller still holds it. */
    public RunLease renewLease(String runId, String leaseToken) throws SQLException {
        RunLease renewed = new RunLease(runId, ownerId, leaseToken,
                Instant.now().plusSeconds(leaseDurationSeconds));
        try (Connection connection = connection();
             PreparedStatement statement = connection.prepareStatement(
                     "UPDATE aster_run SET lease_expires_at=? WHERE id=? AND tenant_id=? AND lease_token=? AND owner_id=?")) {
            statement.setTimestamp(1, Timestamp.from(renewed.expiresAt()));
            statement.setString(2, runId);
            statement.setString(3, TenantContext.get());
            statement.setString(4, leaseToken);
            statement.setString(5, ownerId);
            int updated = statement.executeUpdate();
            return updated == 1 ? renewed : null;
        }
    }

    /** Releases the lease so another instance may claim it. */
    public void releaseLease(String runId, String leaseToken) throws SQLException {
        try (Connection connection = connection();
             PreparedStatement statement = connection.prepareStatement(
                     "UPDATE aster_run SET owner_id=NULL, lease_token=NULL, lease_expires_at=NULL "
                             + "WHERE id=? AND tenant_id=? AND lease_token=? AND owner_id=?")) {
            statement.setString(1, runId);
            statement.setString(2, TenantContext.get());
            statement.setString(3, leaseToken);
            statement.setString(4, ownerId);
            statement.executeUpdate();
        }
    }

    // ── Fencing-token-gated transitions ───────────────────────────────

    /**
     * Compares and sets the run status, gated by the fencing lease token.
     * Only the current lease holder may transition the run.
     */
    public boolean compareAndSetStatus(RunData expected, RunData next, String leaseToken) throws SQLException {
        try (Connection connection = connection();
             PreparedStatement statement = connection.prepareStatement(
                     "UPDATE aster_run SET status=?, completed_at=?, error_text=?, output_text=? "
                             + "WHERE id=? AND tenant_id=? AND status=? AND lease_token=? AND owner_id=?")) {
            statement.setString(1, next.status().value());
            statement.setTimestamp(2, next.completedAt() == null ? null : Timestamp.from(next.completedAt()));
            statement.setString(3, next.error());
            statement.setString(4, next.output());
            statement.setString(5, expected.id());
            statement.setString(6, TenantContext.get());
            statement.setString(7, expected.status().value());
            statement.setString(8, leaseToken);
            statement.setString(9, ownerId);
            return statement.executeUpdate() == 1;
        }
    }

    // ── Orphan detection ──────────────────────────────────────────────

    /** Lists RUNNING runs with expired leases that are eligible for takeover. */
    public List<RunData> orphanedRuns() throws SQLException {
        List<RunData> result = new ArrayList<>();
        try (Connection connection = connection();
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT id, tenant_id, parent_run_id, kind, status, conversation_id, plan_id, step_id, "
                             + "agent_id, model_id, started_at, completed_at, error_text, output_text "
                             + "FROM aster_run WHERE status=? AND tenant_id=? "
                             + "AND (owner_id IS NULL OR lease_expires_at < ?) "
                             + "ORDER BY started_at")) {
            statement.setString(1, RunStatus.RUNNING.value());
            statement.setString(2, TenantContext.get());
            statement.setTimestamp(3, Timestamp.from(Instant.now()));
            try (ResultSet rows = statement.executeQuery()) {
                while (rows.next()) {
                    result.add(new RunData(rows.getString("id"), rows.getString("tenant_id"),
                            rows.getString("parent_run_id"), RunKind.parse(rows.getString("kind")),
                            RunStatus.parse(rows.getString("status")), rows.getString("conversation_id"),
                            rows.getString("plan_id"), rows.getString("step_id"),
                            rows.getString("agent_id"), rows.getString("model_id"),
                            instant(rows.getTimestamp("started_at")),
                            nullableInstant(rows.getTimestamp("completed_at")),
                            rows.getString("error_text"), rows.getString("output_text")));
                }
            }
        }
        return result;
    }

    private void ensureDistributedSchema() {
        try (Connection connection = connection()) {
            try (PreparedStatement alter = connection.prepareStatement(
                    "ALTER TABLE aster_run ADD COLUMN IF NOT EXISTS owner_id VARCHAR(128) NULL")) {
                alter.executeUpdate();
            }
            try (PreparedStatement alter = connection.prepareStatement(
                    "ALTER TABLE aster_run ADD COLUMN IF NOT EXISTS lease_token CHAR(36) NULL")) {
                alter.executeUpdate();
            }
            try (PreparedStatement alter = connection.prepareStatement(
                    "ALTER TABLE aster_run ADD COLUMN IF NOT EXISTS lease_expires_at TIMESTAMP(3) NULL")) {
                alter.executeUpdate();
            }
            try (PreparedStatement alter = connection.prepareStatement(
                    "ALTER TABLE aster_run ADD INDEX IF NOT EXISTS idx_aster_run_owner (owner_id, status, lease_expires_at)")) {
                alter.executeUpdate();
            }
        } catch (SQLException exception) {
            throw new IllegalStateException("failed to initialize distributed run schema", exception);
        }
    }



    private static Instant instant(Timestamp timestamp) {
        return timestamp == null ? Instant.now() : timestamp.toInstant();
    }

    private static Instant nullableInstant(Timestamp timestamp) {
        return timestamp == null ? null : timestamp.toInstant();
    }
}
