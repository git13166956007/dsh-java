package io.github.git13166956007.aster.run;

import io.github.git13166956007.aster.security.TenantContext;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;

public final class MariaDbChatTurnStore implements ChatTurnStore {
    private final String jdbcUrl;
    private final String username;
    private final String password;

    public MariaDbChatTurnStore(String jdbcUrl, String username, String password) {
        this.jdbcUrl = jdbcUrl;
        this.username = username;
        this.password = password;
        ensureSchema();
    }

    @Override
    public java.util.List<ChatTurnData> list(String conversationId) throws Exception {
        java.util.List<ChatTurnData> result = new java.util.ArrayList<>();
        try (Connection connection = connection();
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT id, tenant_id, conversation_id, request_id, request_hash, status, "
                             + "root_run_id, created_at, updated_at FROM aster_chat_turn "
                             + "WHERE tenant_id=? AND conversation_id=? ORDER BY created_at,id")) {
            statement.setString(1, TenantContext.get());
            statement.setString(2, conversationId);
            try (ResultSet rows = statement.executeQuery()) {
                while (rows.next()) result.add(read(rows));
            }
        }
        return result;
    }

    @Override
    public ChatTurnData find(String conversationId, String requestId) throws Exception {
        try (Connection connection = connection();
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT id, tenant_id, conversation_id, request_id, request_hash, status, "
                             + "root_run_id, created_at, updated_at FROM aster_chat_turn "
                             + "WHERE tenant_id=? AND conversation_id=? AND request_id=?")) {
            statement.setString(1, TenantContext.get());
            statement.setString(2, conversationId);
            statement.setString(3, requestId);
            try (ResultSet rows = statement.executeQuery()) {
                return rows.next() ? read(rows) : null;
            }
        }
    }

    @Override
    public ChatTurnData insert(ChatTurnData turn) throws Exception {
        try (Connection connection = connection();
             PreparedStatement statement = connection.prepareStatement(
                     "INSERT INTO aster_chat_turn (id, tenant_id, conversation_id, request_id, request_hash, "
                             + "status, root_run_id, created_at, updated_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)")) {
            statement.setString(1, turn.id());
            statement.setString(2, turn.tenantId());
            statement.setString(3, turn.conversationId());
            statement.setString(4, turn.requestId());
            statement.setString(5, turn.requestHash());
            statement.setString(6, turn.status());
            statement.setString(7, turn.rootRunId());
            statement.setTimestamp(8, Timestamp.from(turn.createdAt()));
            statement.setTimestamp(9, Timestamp.from(turn.updatedAt()));
            statement.executeUpdate();
            return turn;
        }
    }

    @Override
    public void updateRootRun(String turnId, String rootRunId, String status) throws Exception {
        try (Connection connection = connection();
             PreparedStatement statement = connection.prepareStatement(
                     "UPDATE aster_chat_turn SET root_run_id=?, status=?, updated_at=? "
                             + "WHERE id=? AND tenant_id=?")) {
            statement.setString(1, rootRunId);
            statement.setString(2, status);
            statement.setTimestamp(3, Timestamp.from(Instant.now()));
            statement.setString(4, turnId);
            statement.setString(5, TenantContext.get());
            statement.executeUpdate();
        }
    }

    private ChatTurnData read(ResultSet rows) throws SQLException {
        return new ChatTurnData(rows.getString("id"), rows.getString("tenant_id"),
                rows.getString("conversation_id"), rows.getString("request_id"),
                rows.getString("request_hash"), rows.getString("status"),
                rows.getString("root_run_id"), rows.getTimestamp("created_at").toInstant(),
                rows.getTimestamp("updated_at").toInstant());
    }

    private void ensureSchema() {
        try (Connection connection = connection();
             PreparedStatement statement = connection.prepareStatement(
                     "CREATE TABLE IF NOT EXISTS aster_chat_turn ("
                             + "id CHAR(36) NOT NULL PRIMARY KEY, "
                             + "tenant_id VARCHAR(128) NOT NULL DEFAULT 'default', "
                             + "conversation_id CHAR(36) NOT NULL, "
                             + "request_id VARCHAR(128) NOT NULL, "
                             + "request_hash CHAR(64) NOT NULL, "
                             + "status VARCHAR(32) NOT NULL, "
                             + "root_run_id CHAR(36) NULL, "
                             + "created_at TIMESTAMP(3) NOT NULL, "
                             + "updated_at TIMESTAMP(3) NOT NULL, "
                             + "UNIQUE KEY uq_aster_chat_turn_request (tenant_id, conversation_id, request_id), "
                             + "INDEX idx_aster_chat_turn_run (tenant_id, root_run_id)) "
                             + "ENGINE=InnoDB DEFAULT CHARSET=utf8mb4")) {
            statement.executeUpdate();
        } catch (SQLException exception) {
            throw new IllegalStateException("failed to initialize chat turn schema", exception);
        }
    }

    private Connection connection() throws SQLException {
        return DriverManager.getConnection(jdbcUrl, username, password);
    }
}
