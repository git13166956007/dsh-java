package io.github.git13166956007.aster.event;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

public final class MariaDbEventJournal implements EventJournal {
    private final String jdbcUrl;
    private final String username;
    private final String password;
    private final ObjectMapper objectMapper;

    public MariaDbEventJournal(String jdbcUrl, String username, String password, ObjectMapper objectMapper) {
        this.jdbcUrl = jdbcUrl;
        this.username = username;
        this.password = password;
        this.objectMapper = objectMapper == null ? new ObjectMapper() : objectMapper;
        ensureSchema();
    }

    @Override
    public synchronized void append(EventRecord record) throws Exception {
        try (Connection connection = connection();
             PreparedStatement statement = connection.prepareStatement(
                     "INSERT INTO aster_event_journal (event_id, event_name, payload_json, value_json, accepted, reason, error, occurred_at) "
                             + "VALUES (?, ?, ?, ?, ?, ?, ?, ?) ON DUPLICATE KEY UPDATE event_id=VALUES(event_id)")) {
            statement.setString(1, record.id());
            statement.setString(2, record.eventName());
            statement.setString(3, objectMapper.writeValueAsString(record.payload()));
            statement.setString(4, record.value() == null ? null : objectMapper.writeValueAsString(record.value()));
            statement.setBoolean(5, record.accepted());
            statement.setString(6, record.reason());
            statement.setString(7, record.error());
            statement.setTimestamp(8, Timestamp.from(record.occurredAt()));
            statement.executeUpdate();
            EventRecord existing = readById(connection, record.id());
            if (existing == null || !same(existing, record)) {
                throw new IllegalArgumentException(
                        "event ID was already used with different content: " + record.id());
            }
        }
    }

    @Override
    public synchronized List<EventRecord> read() throws Exception {
        List<EventRecord> result = new ArrayList<EventRecord>();
        try (Connection connection = connection();
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT event_id, event_name, payload_json, value_json, accepted, reason, error, occurred_at "
                             + "FROM aster_event_journal ORDER BY id")) {
            try (ResultSet rows = statement.executeQuery()) {
                while (rows.next()) {
                    JsonNode payload = objectMapper.readTree(rows.getString("payload_json"));
                    String valueJson = rows.getString("value_json");
                    JsonNode value = valueJson == null ? null : objectMapper.readTree(valueJson);
                    result.add(new EventRecord(rows.getString("event_id"), rows.getString("event_name"), payload, value,
                            rows.getBoolean("accepted"), rows.getString("reason"), rows.getString("error"),
                            rows.getTimestamp("occurred_at").toInstant()));
                }
            }
        }
        return List.copyOf(result);
    }

    @Override
    public synchronized EventJournalPage read(long afterCursor, int limit) throws Exception {
        if (afterCursor < 0) throw new IllegalArgumentException("event journal cursor must not be negative");
        if (limit <= 0) throw new IllegalArgumentException("event journal page size must be positive");
        List<EventRecord> result = new ArrayList<EventRecord>();
        long nextCursor = afterCursor;
        try (Connection connection = connection();
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT id, event_id, event_name, payload_json, value_json, accepted, reason, error, occurred_at "
                             + "FROM aster_event_journal WHERE id>? ORDER BY id LIMIT ?")) {
            statement.setLong(1, afterCursor);
            statement.setInt(2, limit + 1);
            try (ResultSet rows = statement.executeQuery()) {
                boolean hasMore = false;
                while (rows.next()) {
                    if (result.size() == limit) {
                        hasMore = true;
                        break;
                    }
                    nextCursor = rows.getLong("id");
                    JsonNode payload = objectMapper.readTree(rows.getString("payload_json"));
                    String valueJson = rows.getString("value_json");
                    JsonNode value = valueJson == null ? null : objectMapper.readTree(valueJson);
                    result.add(new EventRecord(rows.getString("event_id"), rows.getString("event_name"), payload, value,
                            rows.getBoolean("accepted"), rows.getString("reason"), rows.getString("error"),
                            rows.getTimestamp("occurred_at").toInstant()));
                }
                return new EventJournalPage(result, nextCursor, hasMore);
            }
        }
    }

    private Connection connection() throws SQLException {
        return DriverManager.getConnection(jdbcUrl, username, password);
    }

    private EventRecord readById(Connection connection, String eventId) throws Exception {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT event_id, event_name, payload_json, value_json, accepted, reason, error, occurred_at "
                        + "FROM aster_event_journal WHERE event_id=?")) {
            statement.setString(1, eventId);
            try (ResultSet rows = statement.executeQuery()) {
                if (!rows.next()) return null;
                String valueJson = rows.getString("value_json");
                return new EventRecord(rows.getString("event_id"), rows.getString("event_name"),
                        objectMapper.readTree(rows.getString("payload_json")),
                        valueJson == null ? null : objectMapper.readTree(valueJson),
                        rows.getBoolean("accepted"), rows.getString("reason"), rows.getString("error"),
                        rows.getTimestamp("occurred_at").toInstant());
            }
        }
    }

    private static boolean same(EventRecord left, EventRecord right) {
        return java.util.Objects.equals(left.eventName(), right.eventName())
                && jsonEquals(left.payload(), right.payload())
                && jsonEquals(left.value(), right.value())
                && left.accepted() == right.accepted()
                && java.util.Objects.equals(left.reason(), right.reason())
                && java.util.Objects.equals(left.error(), right.error());
    }

    private static boolean jsonEquals(Object left, Object right) {
        if (left == right) return true;
        if (left == null || right == null) return false;
        ObjectMapper mapper = new ObjectMapper();
        return mapper.valueToTree(left).equals(mapper.valueToTree(right));
    }

    private void ensureSchema() {
        try (Connection connection = connection();
             PreparedStatement statement = connection.prepareStatement(
                     "CREATE TABLE IF NOT EXISTS aster_event_journal ("
                             + "id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY, "
                             + "event_id CHAR(36) NOT NULL, "
                             + "event_name VARCHAR(255) NOT NULL, payload_json LONGTEXT NOT NULL, "
                             + "value_json LONGTEXT NULL, accepted BOOLEAN NOT NULL, reason TEXT NULL, "
                             + "error TEXT NULL, occurred_at TIMESTAMP(3) NOT NULL, "
                             + "UNIQUE KEY uq_aster_event_journal_event_id (event_id), "
                             + "INDEX idx_aster_event_journal_time (occurred_at, id)) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4")) {
            statement.executeUpdate();
            migrateEventId(connection);
        } catch (SQLException exception) {
            throw new IllegalStateException("failed to initialize event journal schema", exception);
        }
    }

    private static void migrateEventId(Connection connection) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "ALTER TABLE aster_event_journal ADD COLUMN event_id CHAR(36) NULL")) {
            statement.executeUpdate();
        } catch (SQLException exception) {
            if (!isDuplicateColumn(exception)) throw exception;
        }
        try (PreparedStatement statement = connection.prepareStatement(
                "UPDATE aster_event_journal SET event_id=UUID() WHERE event_id IS NULL")) {
            statement.executeUpdate();
        }
        try (PreparedStatement statement = connection.prepareStatement(
                "ALTER TABLE aster_event_journal MODIFY COLUMN event_id CHAR(36) NOT NULL")) {
            statement.executeUpdate();
        }
        try (PreparedStatement statement = connection.prepareStatement(
                "ALTER TABLE aster_event_journal ADD UNIQUE KEY uq_aster_event_journal_event_id (event_id)")) {
            statement.executeUpdate();
        } catch (SQLException exception) {
            if (!isDuplicateKey(exception)) throw exception;
        }
    }

    private static boolean isDuplicateColumn(SQLException exception) {
        String message = exception.getMessage();
        return exception.getErrorCode() == 1060 || (message != null && message.toLowerCase().contains("duplicate column"));
    }

    private static boolean isDuplicateKey(SQLException exception) {
        String message = exception.getMessage();
        return exception.getErrorCode() == 1061 || (message != null && message.toLowerCase().contains("duplicate key"));
    }
}
