package io.github.git13166956007.aster.session.event;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;

/**
 * Tracks the last projected sequence number per conversation so
 * projections know where they left off and can resume incrementally.
 */
public final class ProjectionCheckpoint {
    private final String jdbcUrl;
    private final String username;
    private final String password;

    public ProjectionCheckpoint(String jdbcUrl, String username, String password) {
        this.jdbcUrl = jdbcUrl;
        this.username = username;
        this.password = password;
        ensureSchema();
    }

    /** Returns the last projected sequence number, or 0 if never projected. */
    public long lastSequence(String conversationId) throws SQLException {
        try (Connection connection = connection();
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT last_sequence FROM aster_projection_checkpoint WHERE conversation_id=?")) {
            statement.setString(1, conversationId);
            try (ResultSet rows = statement.executeQuery()) {
                return rows.next() ? rows.getLong(1) : 0;
            }
        }
    }

    /** Records that all events up to (and including) the given sequence have been projected. */
    public void mark(String conversationId, long sequence) throws SQLException {
        try (Connection connection = connection();
             PreparedStatement statement = connection.prepareStatement(
                     "INSERT INTO aster_projection_checkpoint (conversation_id, last_sequence, updated_at) "
                             + "VALUES (?, ?, ?) ON DUPLICATE KEY UPDATE last_sequence=VALUES(last_sequence), "
                             + "updated_at=VALUES(updated_at)")) {
            statement.setString(1, conversationId);
            statement.setLong(2, sequence);
            statement.setString(3, Instant.now().toString());
            statement.executeUpdate();
        }
    }

    /** Removes all checkpoint records for a conversation (for rebuild). */
    public void reset(String conversationId) throws SQLException {
        try (Connection connection = connection();
             PreparedStatement statement = connection.prepareStatement(
                     "DELETE FROM aster_projection_checkpoint WHERE conversation_id=?")) {
            statement.setString(1, conversationId);
            statement.executeUpdate();
        }
    }

    private void ensureSchema() {
        try (Connection connection = connection();
             PreparedStatement statement = connection.prepareStatement(
                     "CREATE TABLE IF NOT EXISTS aster_projection_checkpoint ("
                             + "conversation_id CHAR(36) NOT NULL PRIMARY KEY, "
                             + "last_sequence BIGINT NOT NULL DEFAULT 0, "
                             + "updated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3)) "
                             + "ENGINE=InnoDB DEFAULT CHARSET=utf8mb4")) {
            statement.executeUpdate();
        } catch (SQLException exception) {
            throw new IllegalStateException("failed to initialize projection checkpoint schema", exception);
        }
    }

    private Connection connection() throws SQLException {
        return DriverManager.getConnection(jdbcUrl, username, password);
    }
}
