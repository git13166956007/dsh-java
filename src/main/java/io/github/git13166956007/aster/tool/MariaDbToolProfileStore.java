package io.github.git13166956007.aster.tool;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;
import io.github.git13166956007.aster.security.TenantContext;

public final class MariaDbToolProfileStore implements ToolProfileStore {
    private final String jdbcUrl;
    private final String username;
    private final String password;
    private final ObjectMapper objectMapper;

    public MariaDbToolProfileStore(String jdbcUrl, String username, String password, ObjectMapper objectMapper) {
        this.jdbcUrl = jdbcUrl;
        this.username = username;
        this.password = password;
        this.objectMapper = objectMapper;
        ensureSchema();
    }

    private static String tenantId() {
        return TenantContext.get();
    }

    @Override
    public List<ToolProfileData> list() throws SQLException {
        List<ToolProfileData> result = new ArrayList<ToolProfileData>();
        try (Connection connection = connection();
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT name, description, input_schema_json, result_text, enabled, approval_required FROM aster_tool_definition "
                             + "WHERE source_type='custom' AND tenant_id=? ORDER BY name")) {
            statement.setString(1, tenantId());
            try (ResultSet rows = statement.executeQuery()) {
                while (rows.next()) {
                    result.add(new ToolProfileData(rows.getString("name"), rows.getString("description"),
                            objectMapper.readTree(rows.getString("input_schema_json")).isObject()
                                    ? (ObjectNode) objectMapper.readTree(rows.getString("input_schema_json"))
                                    : objectMapper.createObjectNode(),
                            rows.getString("result_text"), rows.getBoolean("enabled"), rows.getBoolean("approval_required")));
                }
            }
        }
        return result;
    }

    @Override
    public void save(ToolProfileData profile) throws SQLException {
        try (Connection connection = connection();
             PreparedStatement statement = connection.prepareStatement(
                     "INSERT INTO aster_tool_definition (name, source_type, description, input_schema_json, result_text, enabled, approval_required, tenant_id) "
                             + "VALUES (?, 'custom', ?, ?, ?, ?, ?, ?) ON DUPLICATE KEY UPDATE source_type='custom', "
                             + "description=VALUES(description), input_schema_json=VALUES(input_schema_json), "
                             + "result_text=VALUES(result_text), enabled=VALUES(enabled), approval_required=VALUES(approval_required)")) {
            statement.setString(1, profile.name());
            statement.setString(2, profile.description());
            statement.setString(3, objectMapper.writeValueAsString(profile.parameters()));
            statement.setString(4, profile.result());
            statement.setBoolean(5, profile.enabled());
            statement.setBoolean(6, profile.approvalRequired());
            statement.setString(7, tenantId());
            statement.executeUpdate();
        }
    }

    @Override
    public void delete(String name) throws SQLException {
        try (Connection connection = connection();
             PreparedStatement statement = connection.prepareStatement(
                     "DELETE FROM aster_tool_definition WHERE name=? AND source_type='custom' AND tenant_id=?")) {
            statement.setString(1, name);
            statement.setString(2, tenantId());
            statement.executeUpdate();
        }
    }

    private void ensureSchema() {
        try (Connection connection = connection();
             PreparedStatement statement = connection.prepareStatement(
                     "CREATE TABLE IF NOT EXISTS aster_tool_definition (name VARCHAR(128) NOT NULL, "
                             + "source_type VARCHAR(32) NOT NULL, source_id VARCHAR(255) NULL, description TEXT NOT NULL, "
                             + "input_schema_json LONGTEXT NOT NULL, result_text LONGTEXT NULL, enabled BOOLEAN NOT NULL DEFAULT TRUE, "
                             + "approval_required BOOLEAN NOT NULL DEFAULT FALSE, tenant_id VARCHAR(128) NOT NULL DEFAULT 'default', "
                             + "version BIGINT NOT NULL DEFAULT 1, updated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) "
                             + "ON UPDATE CURRENT_TIMESTAMP(3), PRIMARY KEY (name, tenant_id), "
                             + "INDEX idx_aster_tool_source (source_type, source_id)) "
                             + "ENGINE=InnoDB DEFAULT CHARSET=utf8mb4")) {
            statement.executeUpdate();
            try (PreparedStatement alter = connection.prepareStatement(
                    "ALTER TABLE aster_tool_definition ADD COLUMN IF NOT EXISTS result_text LONGTEXT NULL")) {
                alter.executeUpdate();
            }
            try (PreparedStatement alter = connection.prepareStatement(
                    "ALTER TABLE aster_tool_definition ADD COLUMN IF NOT EXISTS approval_required BOOLEAN NOT NULL DEFAULT FALSE")) {
                alter.executeUpdate();
            }
            try (PreparedStatement alter = connection.prepareStatement(
                    "ALTER TABLE aster_tool_definition ADD COLUMN IF NOT EXISTS tenant_id VARCHAR(128) NOT NULL DEFAULT 'default'")) {
                alter.executeUpdate();
            }
            try (PreparedStatement alter = connection.prepareStatement(
                    "ALTER TABLE aster_tool_definition ADD INDEX IF NOT EXISTS idx_aster_tool_tenant (tenant_id, source_type, name)")) {
                alter.executeUpdate();
            }
        } catch (SQLException exception) {
            throw new IllegalStateException("failed to initialize tool profile schema", exception);
        }
    }

    private Connection connection() throws SQLException {
        return DriverManager.getConnection(jdbcUrl, username, password);
    }
}
