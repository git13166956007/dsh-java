package io.github.git13166956007.aster.memory;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import io.github.git13166956007.aster.security.TenantContext;

public class MariaDbMemoryStore implements MemoryStore {
    private final String jdbcUrl;
    private final String username;
    private final String password;

    public MariaDbMemoryStore(String jdbcUrl, String username, String password) {
        this.jdbcUrl = jdbcUrl;
        this.username = username;
        this.password = password;
        ensureSchema();
    }

    private static String tenantId() {
        return TenantContext.get();
    }

    @Override
    public MemoryRecordData find(long id) throws SQLException {
        try (Connection connection = connection(); PreparedStatement statement = connection.prepareStatement(
                "SELECT id, namespace, subject_key, memory_type, content, metadata_json, importance, created_at, updated_at "
                        + "FROM aster_memory WHERE id=? AND tenant_id=?")) {
            statement.setLong(1, id);
            statement.setString(2, tenantId());
            try (ResultSet rows = statement.executeQuery()) {
                return rows.next() ? read(rows) : null;
            }
        }
    }

    @Override
    public List<MemoryRecordData> list(String namespace, String subjectKey, int limit) throws SQLException {
        return query(namespace, subjectKey, null, limit);
    }

    @Override
    public List<MemoryRecordData> search(String namespace, String subjectKey, String query, int limit) throws SQLException {
        return query(namespace, subjectKey, query, limit);
    }

    @Override
    public MemoryRecordData save(MemoryRecordData memory) throws SQLException {
        String tenant = tenantId();
        if (memory.id() > 0) {
            try (Connection connection = connection();
                 PreparedStatement statement = connection.prepareStatement(
                         "UPDATE aster_memory SET namespace=?, subject_key=?, memory_type=?, content=?, metadata_json=?, importance=? WHERE id=? AND tenant_id=?")) {
                bind(statement, memory);
                statement.setLong(7, memory.id());
                statement.setString(8, tenant);
                statement.executeUpdate();
                return readById(memory.id());
            }
        }
        try (Connection connection = connection();
             PreparedStatement statement = connection.prepareStatement(
                     "INSERT INTO aster_memory (namespace, subject_key, memory_type, content, metadata_json, importance, tenant_id) "
                             + "VALUES (?, ?, ?, ?, ?, ?, ?)", java.sql.Statement.RETURN_GENERATED_KEYS)) {
            bind(statement, memory);
            statement.setString(7, tenant);
            statement.executeUpdate();
            try (ResultSet keys = statement.getGeneratedKeys()) {
                keys.next();
                return readById(keys.getLong(1));
            }
        }
    }

    @Override
    public void delete(long id) throws SQLException {
        try (Connection connection = connection();
             PreparedStatement statement = connection.prepareStatement("DELETE FROM aster_memory WHERE id=? AND tenant_id=?")) {
            statement.setLong(1, id);
            statement.setString(2, tenantId());
            statement.executeUpdate();
        }
    }

    private List<MemoryRecordData> query(String namespace, String subjectKey, String query, int limit) throws SQLException {
        String tenant = tenantId();
        String sql = query == null || query.isBlank()
                ? "SELECT id, namespace, subject_key, memory_type, content, metadata_json, importance, created_at, updated_at "
                + "FROM aster_memory WHERE namespace=? AND subject_key=? AND tenant_id=? ORDER BY updated_at DESC LIMIT ?"
                : "SELECT id, namespace, subject_key, memory_type, content, metadata_json, importance, created_at, updated_at "
                + "FROM aster_memory WHERE namespace=? AND subject_key=? AND tenant_id=? AND content LIKE ? ORDER BY importance DESC, updated_at DESC LIMIT ?";
        List<MemoryRecordData> result = new ArrayList<MemoryRecordData>();
        try (Connection connection = connection(); PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, namespace);
            statement.setString(2, subjectKey);
            statement.setString(3, tenant);
            if (query == null || query.isBlank()) statement.setInt(4, Math.max(1, Math.min(limit, 100)));
            else {
                statement.setString(4, "%" + query.trim() + "%");
                statement.setInt(5, Math.max(1, Math.min(limit, 100)));
            }
            try (ResultSet rows = statement.executeQuery()) {
                while (rows.next()) result.add(read(rows));
            }
        }
        return result;
    }

    private MemoryRecordData readById(long id) throws SQLException {
        MemoryRecordData saved = find(id);
        if (saved == null) throw new SQLException("memory was not saved: " + id);
        return saved;
    }

    private static void bind(PreparedStatement statement, MemoryRecordData memory) throws SQLException {
        statement.setString(1, memory.namespace());
        statement.setString(2, memory.subjectKey());
        statement.setString(3, memory.memoryType());
        statement.setString(4, memory.content());
        statement.setString(5, memory.metadataJson());
        statement.setDouble(6, memory.importance());
    }

    private static MemoryRecordData read(ResultSet rows) throws SQLException {
        return new MemoryRecordData(rows.getLong("id"), rows.getString("namespace"), rows.getString("subject_key"),
                rows.getString("memory_type"), rows.getString("content"), rows.getString("metadata_json"),
                rows.getDouble("importance"), instant(rows.getTimestamp("created_at")), instant(rows.getTimestamp("updated_at")));
    }

    private void ensureSchema() {
        try (Connection connection = connection(); PreparedStatement statement = connection.prepareStatement(
                "CREATE TABLE IF NOT EXISTS aster_memory (id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY, "
                        + "namespace VARCHAR(128) NOT NULL, subject_key VARCHAR(255) NOT NULL, memory_type VARCHAR(32) NOT NULL, "
                        + "content LONGTEXT NOT NULL, metadata_json TEXT NULL, importance DECIMAL(5,4) NOT NULL DEFAULT 0.5000, "
                        + "tenant_id VARCHAR(128) NOT NULL DEFAULT 'default', "
                        + "created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3), updated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3), "
                        + "INDEX idx_aster_memory_subject (namespace, subject_key, updated_at), "
                        + "INDEX idx_aster_memory_tenant (tenant_id, namespace, subject_key)) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4")) {
            statement.executeUpdate();
            try (PreparedStatement alter = connection.prepareStatement(
                    "ALTER TABLE aster_memory ADD COLUMN IF NOT EXISTS tenant_id VARCHAR(128) NOT NULL DEFAULT 'default'")) {
                alter.executeUpdate();
            }
            try (PreparedStatement alter = connection.prepareStatement(
                    "ALTER TABLE aster_memory ADD INDEX IF NOT EXISTS idx_aster_memory_tenant (tenant_id, namespace, subject_key)")) {
                alter.executeUpdate();
            }
        } catch (SQLException exception) {
            throw new IllegalStateException("failed to initialize memory schema", exception);
        }
    }

    private Connection connection() throws SQLException {
        return DriverManager.getConnection(jdbcUrl, username, password);
    }

    private static Instant instant(Timestamp timestamp) {
        return timestamp == null ? Instant.now() : timestamp.toInstant();
    }
}
