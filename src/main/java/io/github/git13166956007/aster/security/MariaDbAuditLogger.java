package io.github.git13166956007.aster.security;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** MariaDB-backed append-only audit trail. */
public final class MariaDbAuditLogger implements AuditLogger {
    private final String jdbcUrl;
    private final String username;
    private final String password;
    private final int queryLimit;

    public MariaDbAuditLogger(String jdbcUrl, String username, String password, int queryLimit) {
        this.jdbcUrl = jdbcUrl;
        this.username = username;
        this.password = password;
        this.queryLimit = queryLimit;
        ensureSchema();
    }

    @Override
    public void log(Principal principal, String action, String resourceType, String resourceId,
                    String outcome, String detail) {
        String tenantId = principal == null ? TenantContext.get() : principal.tenantId();
        String userId = principal == null ? "system" : principal.userId();
        try (Connection connection = connection();
             PreparedStatement statement = connection.prepareStatement(
                     "INSERT INTO aster_audit_event (tenant_id, user_id, action, resource_type, resource_id, outcome, detail) "
                             + "VALUES (?, ?, ?, ?, ?, ?, ?)")) {
            statement.setString(1, tenantId);
            statement.setString(2, userId);
            statement.setString(3, action);
            statement.setString(4, resourceType);
            statement.setString(5, resourceId);
            statement.setString(6, outcome);
            statement.setString(7, detail);
            statement.executeUpdate();
        } catch (SQLException exception) {
            System.err.println("[aster] failed to persist audit event: " + exception.getMessage());
        }
    }

    @Override
    public void logAllowed(Principal principal, String action, String resourceType, String resourceId, String detail) {
        log(principal, action, resourceType, resourceId, "ALLOWED", detail);
    }

    @Override
    public void logDenied(Principal principal, String action, String resourceType, String resourceId, String detail) {
        log(principal, action, resourceType, resourceId, "DENIED", detail);
    }

    @Override
    public List<AuditEvent> recentForTenant(String tenantId) {
        try {
            return queryRecentForTenant(tenantId);
        } catch (SQLException exception) {
            System.err.println("[aster] failed to query audit events: " + exception.getMessage());
            return List.of();
        }
    }

    private List<AuditEvent> queryRecentForTenant(String tenantId) throws SQLException {
        List<AuditEvent> result = new ArrayList<AuditEvent>();
        try (Connection connection = connection();
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT id, tenant_id, user_id, action, resource_type, resource_id, outcome, detail, created_at "
                             + "FROM aster_audit_event WHERE tenant_id=? ORDER BY created_at DESC LIMIT ?")) {
            statement.setString(1, tenantId);
            statement.setInt(2, queryLimit);
            try (ResultSet rows = statement.executeQuery()) {
                while (rows.next()) {
                    result.add(new AuditEvent(
                            String.valueOf(rows.getLong("id")),
                            rows.getObject("created_at", OffsetDateTime.class),
                            rows.getString("tenant_id"),
                            rows.getString("user_id"),
                            rows.getString("action"),
                            rows.getString("resource_type"),
                            rows.getString("resource_id"),
                            rows.getString("outcome"),
                            rows.getString("detail")));
                }
            }
        }
        return List.copyOf(result);
    }

    private void ensureSchema() {
        try (Connection connection = connection();
             PreparedStatement statement = connection.prepareStatement(
                     "CREATE TABLE IF NOT EXISTS aster_audit_event ("
                             + "id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY, "
                             + "tenant_id VARCHAR(128) NOT NULL DEFAULT 'default', "
                             + "user_id VARCHAR(128) NOT NULL, "
                             + "action VARCHAR(128) NOT NULL, "
                             + "resource_type VARCHAR(64) NOT NULL, "
                             + "resource_id VARCHAR(255) NULL, "
                             + "outcome VARCHAR(32) NOT NULL, "
                             + "detail TEXT NULL, "
                             + "created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3), "
                             + "INDEX idx_aster_audit_tenant_time (tenant_id, created_at DESC)) "
                             + "ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci")) {
            statement.executeUpdate();
        } catch (SQLException exception) {
            throw new IllegalStateException("failed to initialize aster_audit_event table", exception);
        }
    }

    private Connection connection() throws SQLException {
        return DriverManager.getConnection(jdbcUrl, username, password);
    }
}
