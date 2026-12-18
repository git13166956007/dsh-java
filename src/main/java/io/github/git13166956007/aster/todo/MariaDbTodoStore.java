package io.github.git13166956007.aster.todo;

import io.github.git13166956007.aster.security.TenantContext;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

public final class MariaDbTodoStore implements TodoStore {
    private final String jdbcUrl;
    private final String username;
    private final String password;

    public MariaDbTodoStore(String jdbcUrl, String username, String password) {
        this.jdbcUrl = jdbcUrl;
        this.username = username;
        this.password = password;
        ensureSchema();
    }

    @Override
    public List<TodoItem> list(String conversationId) throws SQLException {
        List<TodoItem> result = new ArrayList<TodoItem>();
        try (Connection connection = connection();
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT id, conversation_id, list_name, text, done, in_progress, position, created_at, updated_at "
                             + "FROM aster_todo_task WHERE tenant_id=? AND conversation_id=? "
                             + "ORDER BY list_name, position, created_at")) {
            statement.setString(1, TenantContext.get());
            statement.setString(2, conversationId);
            try (ResultSet rows = statement.executeQuery()) {
                while (rows.next()) result.add(read(rows));
            }
        }
        return result;
    }

    @Override
    public TodoItem add(String conversationId, String listName, String text) throws SQLException {
        String normalizedList = listName == null || listName.isBlank() ? "main" : listName.trim();
        String id = java.util.UUID.randomUUID().toString();
        Instant now = Instant.now();
        int position = 0;
        try (Connection connection = connection();
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT COALESCE(MAX(position), -1) + 1 FROM aster_todo_task "
                             + "WHERE tenant_id=? AND conversation_id=? AND list_name=?")) {
            statement.setString(1, TenantContext.get());
            statement.setString(2, conversationId);
            statement.setString(3, normalizedList);
            try (ResultSet rows = statement.executeQuery()) {
                if (rows.next()) position = rows.getInt(1);
            }
        }
        try (Connection connection = connection();
             PreparedStatement statement = connection.prepareStatement(
                     "INSERT INTO aster_todo_task (id, tenant_id, conversation_id, list_name, text, done, position, "
                             + "created_at, updated_at) VALUES (?, ?, ?, ?, ?, 0, ?, ?, ?)")) {
            statement.setString(1, id);
            statement.setString(2, TenantContext.get());
            statement.setString(3, conversationId);
            statement.setString(4, normalizedList);
            statement.setString(5, text);
            statement.setInt(6, position);
            statement.setTimestamp(7, Timestamp.from(now));
            statement.setTimestamp(8, Timestamp.from(now));
            statement.executeUpdate();
        }
        return new TodoItem(id, conversationId, normalizedList, text, false, position, now, now);
    }

    @Override
    public boolean setDone(String conversationId, String todoId, boolean done) throws SQLException {
        try (Connection connection = connection();
             PreparedStatement statement = connection.prepareStatement(
                     "UPDATE aster_todo_task SET done=?, in_progress=FALSE, updated_at=? "
                             + "WHERE id=? AND conversation_id=? AND tenant_id=?")) {
            statement.setBoolean(1, done);
            statement.setTimestamp(2, Timestamp.from(Instant.now()));
            statement.setString(3, todoId);
            statement.setString(4, conversationId);
            statement.setString(5, TenantContext.get());
            return statement.executeUpdate() > 0;
        }
    }

    @Override
    public boolean setInProgress(String conversationId, String todoId, boolean inProgress) throws SQLException {
        try (Connection connection = connection();
             PreparedStatement statement = connection.prepareStatement(
                     "UPDATE aster_todo_task SET done=FALSE, in_progress=?, updated_at=? "
                             + "WHERE id=? AND conversation_id=? AND tenant_id=?")) {
            statement.setBoolean(1, inProgress);
            statement.setTimestamp(2, Timestamp.from(Instant.now()));
            statement.setString(3, todoId);
            statement.setString(4, conversationId);
            statement.setString(5, TenantContext.get());
            return statement.executeUpdate() > 0;
        }
    }

    @Override
    public boolean delete(String conversationId, String todoId) throws SQLException {
        try (Connection connection = connection();
             PreparedStatement statement = connection.prepareStatement(
                     "DELETE FROM aster_todo_task WHERE id=? AND conversation_id=? AND tenant_id=?")) {
            statement.setString(1, todoId);
            statement.setString(2, conversationId);
            statement.setString(3, TenantContext.get());
            return statement.executeUpdate() > 0;
        }
    }

    private TodoItem read(ResultSet rows) throws SQLException {
        return new TodoItem(rows.getString("id"), rows.getString("conversation_id"),
                rows.getString("list_name"), rows.getString("text"), rows.getBoolean("done"), rows.getBoolean("in_progress"),
                rows.getInt("position"), instant(rows.getTimestamp("created_at")),
                instant(rows.getTimestamp("updated_at")));
    }

    private void ensureSchema() {
        try (Connection connection = connection();
             PreparedStatement statement = connection.prepareStatement(
                     "CREATE TABLE IF NOT EXISTS aster_todo_task ("
                             + "id VARCHAR(36) NOT NULL PRIMARY KEY, "
                             + "tenant_id VARCHAR(128) NOT NULL DEFAULT 'default', "
                             + "conversation_id VARCHAR(64) NOT NULL, "
                             + "list_name VARCHAR(128) NOT NULL DEFAULT 'main', "
                             + "text LONGTEXT NOT NULL, done BOOLEAN NOT NULL DEFAULT FALSE, in_progress BOOLEAN NOT NULL DEFAULT FALSE, "
                             + "position INT NOT NULL DEFAULT 0, "
                             + "created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3), "
                             + "updated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3), "
                             + "INDEX idx_aster_todo_conversation (tenant_id, conversation_id, list_name, position)) "
                             + "ENGINE=InnoDB DEFAULT CHARSET=utf8mb4")) {
            statement.executeUpdate();
            try (PreparedStatement migration = connection.prepareStatement(
                    "ALTER TABLE aster_todo_task ADD COLUMN IF NOT EXISTS in_progress BOOLEAN NOT NULL DEFAULT FALSE")) {
                migration.executeUpdate();
            }
        } catch (SQLException exception) {
            throw new IllegalStateException("failed to initialize todo schema", exception);
        }
    }

    private Connection connection() throws SQLException {
        return DriverManager.getConnection(jdbcUrl, username, password);
    }

    private static Instant instant(Timestamp timestamp) {
        return timestamp == null ? Instant.now() : timestamp.toInstant();
    }
}
