package io.github.git13166956007.aster.context;

import io.github.git13166956007.aster.agent.ChatMessage;
import io.github.git13166956007.aster.security.TenantContext;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import tools.jackson.databind.ObjectMapper;
import io.github.git13166956007.aster.session.event.MariaDbSessionEventLog;
import io.github.git13166956007.aster.session.event.SessionEventCodec;
import io.github.git13166956007.aster.session.event.SessionEventLog;
import io.github.git13166956007.aster.session.event.SessionEventProjection;
import io.github.git13166956007.aster.session.event.SessionEventTypes;

public final class MariaDbConversationStore implements ConversationStore {
    private final String jdbcUrl;
    private final String username;
    private final String password;
    private final ObjectMapper objectMapper;
    private final MariaDbSessionEventLog eventLog;

    public MariaDbConversationStore(String jdbcUrl, String username, String password) {
        this(jdbcUrl, username, password, new ObjectMapper());
    }

    public MariaDbConversationStore(String jdbcUrl, String username, String password, ObjectMapper objectMapper) {
        this.jdbcUrl = jdbcUrl;
        this.username = username;
        this.password = password;
        this.objectMapper = objectMapper == null ? new ObjectMapper() : objectMapper;
        this.eventLog = new MariaDbSessionEventLog(jdbcUrl, username, password, this.objectMapper);
        ensureSchema();
    }

    @Override
    public String open(String conversationId, String title) throws Exception {
        String id = conversationId == null || conversationId.trim().isEmpty()
                ? UUID.randomUUID().toString() : conversationId.trim();
        try (Connection connection = connection()) {
            connection.setAutoCommit(false);
            try (PreparedStatement statement = connection.prepareStatement(
                    "INSERT IGNORE INTO aster_conversation (id, title, tenant_id) VALUES (?, ?, ?)")) {
                statement.setString(1, id);
                statement.setString(2, shorten(title));
                statement.setString(3, TenantContext.get());
                int inserted = statement.executeUpdate();
                if (inserted > 0) eventLog.append(connection, id, SessionEventTypes.CREATED,
                        objectMapper.createObjectNode().put("title", shorten(title)));
                connection.commit();
            } catch (Exception exception) {
                connection.rollback();
                throw exception;
            }
        }
        return id;
    }

    @Override
    public SessionEventLog eventLog() { return eventLog; }

    @Override
    public List<ConversationInfo> list(int limit) throws SQLException {
        if (limit <= 0) return List.of();
        List<ConversationInfo> result = new ArrayList<>();
        try (Connection connection = connection();
            PreparedStatement statement = connection.prepareStatement(
                     "SELECT id FROM aster_conversation WHERE tenant_id=?")) {
            statement.setString(1, TenantContext.get());
            try (ResultSet rows = statement.executeQuery()) {
                while (rows.next()) {
                    String id = rows.getString("id");
                    SessionEventProjection.Snapshot snapshot = projection(id);
                    if (snapshot.updatedAt() != null && !snapshot.deleted()) {
                        result.add(new ConversationInfo(id, snapshot.title(), snapshot.messages().size(),
                                snapshot.createdAt(), snapshot.updatedAt()));
                    }
                }
            }
        }
        return result.stream().sorted(Comparator.comparing(ConversationInfo::updatedAt).reversed()
                        .thenComparing(ConversationInfo::id)).limit(limit).toList();
    }

    @Override
    public void rename(String conversationId, String title) throws Exception {
        try (Connection connection = connection()) {
            connection.setAutoCommit(false);
            try (PreparedStatement statement = connection.prepareStatement(
                    "SELECT 1 FROM aster_conversation WHERE id=? AND tenant_id=? FOR UPDATE")) {
                statement.setString(1, conversationId);
                statement.setString(2, TenantContext.get());
                try (ResultSet rows = statement.executeQuery()) {
                    if (!rows.next()) throw new IllegalArgumentException("unknown conversation: " + conversationId);
                }
                if (isDeleted(connection, conversationId))
                    throw new IllegalStateException("conversation is deleted: " + conversationId);
                try (PreparedStatement update = connection.prepareStatement(
                        "UPDATE aster_conversation SET title=? WHERE id=?")) {
                    update.setString(1, shorten(title));
                    update.setString(2, conversationId);
                    update.executeUpdate();
                }
                eventLog.append(connection, conversationId, SessionEventTypes.RENAMED,
                        objectMapper.createObjectNode().put("title", shorten(title)));
                connection.commit();
            } catch (Exception exception) {
                connection.rollback();
                throw exception;
            }
        }
    }

    @Override
    public boolean delete(String conversationId) throws Exception {
        try (Connection connection = connection()) {
            connection.setAutoCommit(false);
            try (PreparedStatement stmt = connection.prepareStatement(
                    "SELECT 1 FROM aster_conversation WHERE id=? AND tenant_id=? FOR UPDATE")) {
                stmt.setString(1, conversationId);
                stmt.setString(2, TenantContext.get());
                try (ResultSet rows = stmt.executeQuery()) {
                    if (!rows.next() || isDeleted(connection, conversationId)) {
                        connection.commit();
                        return false;
                    }
                }
                eventLog.append(connection, conversationId, SessionEventTypes.DELETED, objectMapper.createObjectNode());
                connection.commit();
                return true;
            } catch (SQLException | RuntimeException exception) {
                connection.rollback();
                throw exception;
            }
        }
    }

    @Override
    public List<ConversationSearchResult> search(String query, int limit) throws SQLException {
        if (limit <= 0) return List.of();
        List<ConversationSearchResult> result = new ArrayList<>();
        String normalized = query.toLowerCase(java.util.Locale.ROOT);
        for (ConversationInfo info : list(Integer.MAX_VALUE)) {
            if (result.size() >= limit) break;
            SessionEventProjection.Snapshot snapshot = projection(info.id());
            for (int index = 0; index < snapshot.messages().size() && result.size() < limit; index++) {
                ChatMessage message = snapshot.messages().get(index);
                if (message.content() != null && message.content().toLowerCase(java.util.Locale.ROOT).contains(normalized)) {
                    result.add(new ConversationSearchResult(info.id(), index, message.role().value(),
                            message.content(), snapshot.title()));
                }
            }
        }
        return result;
    }

    @Override
    public List<ChatMessage> load(String conversationId, int limit) throws SQLException {
        if (limit <= 0) return List.of();
        try {
            List<ChatMessage> projected = SessionEventProjection.messages(eventLog.read(conversationId));
            int from = Math.max(0, projected.size() - limit);
            return List.copyOf(projected.subList(from, projected.size()));
        } catch (Exception exception) {
            throw new SQLException("failed to read session event stream", exception);
        }
    }

    @Override
    public void append(String conversationId, ChatMessage message) throws Exception {
        append(conversationId, UUID.randomUUID().toString(), message);
    }

    @Override
    public void append(String conversationId, String eventId, ChatMessage message) throws Exception {
        if (message.role() == ChatMessage.Role.SYSTEM) return;
        try (Connection connection = connection()) {
            connection.setAutoCommit(false);
            try {
                if (!conversationExists(connection, conversationId))
                    throw new IllegalArgumentException("unknown conversation: " + conversationId);
                if (isDeleted(connection, conversationId))
                    throw new IllegalStateException("conversation is deleted: " + conversationId);
                String eventType = switch (message.role()) {
                    case USER -> SessionEventTypes.USER_MESSAGE;
                    case ASSISTANT -> SessionEventTypes.ASSISTANT_MESSAGE;
                    case TOOL -> SessionEventTypes.TOOL_MESSAGE;
                    case SYSTEM -> null;
                };
                if (eventType != null) eventLog.append(connection, conversationId, eventId, eventType,
                        SessionEventCodec.message(objectMapper, message));
                connection.commit();
            } catch (Exception exception) {
                connection.rollback();
                throw exception;
            }
        }
    }

    @Override
    public boolean exists(String conversationId) throws SQLException {
        SessionEventProjection.Snapshot snapshot = projection(conversationId);
        return snapshot.updatedAt() != null && !snapshot.deleted();
    }

    @Override
    public ConversationSummary loadSummary(String conversationId) throws SQLException {
        return projection(conversationId).summary();
    }

    @Override
    public void saveSummary(String conversationId, ConversationSummary summary) throws Exception {
        try (Connection connection = connection()) {
            connection.setAutoCommit(false);
            try {
                if (!conversationExists(connection, conversationId))
                    throw new IllegalArgumentException("unknown conversation: " + conversationId);
                if (isDeleted(connection, conversationId))
                    throw new IllegalStateException("conversation is deleted: " + conversationId);
                eventLog.append(connection, conversationId, SessionEventTypes.SUMMARY_UPDATED,
                        objectMapper.createObjectNode().put("content", summary.content())
                                .put("coveredMessageCount", summary.coveredMessageCount()));
                connection.commit();
            } catch (Exception exception) {
                connection.rollback();
                throw exception;
            }
        }
    }

    @Override
    public boolean saveSummaryIfNewer(String conversationId, ConversationSummary summary) throws Exception {
        try (Connection connection = connection()) {
            connection.setAutoCommit(false);
            try (PreparedStatement stmt = connection.prepareStatement(
                    "SELECT 1 FROM aster_conversation WHERE id=? AND tenant_id=? FOR UPDATE")) {
                stmt.setString(1, conversationId);
                stmt.setString(2, TenantContext.get());
                try (ResultSet rows = stmt.executeQuery()) {
                    if (!rows.next()) throw new IllegalArgumentException("unknown conversation: " + conversationId);
                }
                if (isDeleted(connection, conversationId))
                    throw new IllegalStateException("conversation is deleted: " + conversationId);
                ConversationSummary current = SessionEventProjection.project(
                        eventLog.read(connection, conversationId)).summary();
                if (current != null && current.coveredMessageCount() >= summary.coveredMessageCount()) {
                    connection.commit();
                    return false;
                }
                eventLog.append(connection, conversationId, SessionEventTypes.SUMMARY_UPDATED,
                        objectMapper.createObjectNode().put("content", summary.content())
                                .put("coveredMessageCount", summary.coveredMessageCount()));
                connection.commit();
                return true;
            } catch (Exception exception) {
                connection.rollback();
                throw exception;
            }
        }
    }

    private boolean conversationExists(Connection connection, String conversationId) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT 1 FROM aster_conversation WHERE id=? AND tenant_id=?")) {
            statement.setString(1, conversationId);
            statement.setString(2, TenantContext.get());
            try (ResultSet rows = statement.executeQuery()) { return rows.next(); }
        }
    }

    private boolean isDeleted(Connection connection, String conversationId) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT 1 FROM aster_session_event WHERE session_id=? AND event_type=? LIMIT 1")) {
            statement.setString(1, conversationId);
            statement.setString(2, SessionEventTypes.DELETED);
            try (ResultSet rows = statement.executeQuery()) { return rows.next(); }
        }
    }

    private SessionEventProjection.Snapshot projection(String conversationId) throws SQLException {
        try {
            return SessionEventProjection.project(eventLog.read(conversationId));
        } catch (Exception exception) {
            throw sqlException("failed to project session events", exception);
        }
    }

    private void ensureSchema() {
        try (Connection connection = connection();
             PreparedStatement statement = connection.prepareStatement(
                     "CREATE TABLE IF NOT EXISTS aster_conversation ("
                             + "id CHAR(36) NOT NULL PRIMARY KEY, title VARCHAR(255) NOT NULL, "
                             + "created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3), "
                             + "updated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) "
                             + "ON UPDATE CURRENT_TIMESTAMP(3)) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4")) {
            statement.executeUpdate();
            try (PreparedStatement alter = connection.prepareStatement(
                    "ALTER TABLE aster_conversation ADD COLUMN IF NOT EXISTS summary_text LONGTEXT NULL")) {
                alter.executeUpdate();
            }
            try (PreparedStatement alter = connection.prepareStatement(
                    "ALTER TABLE aster_conversation ADD COLUMN IF NOT EXISTS summary_message_count INT NOT NULL DEFAULT 0")) {
                alter.executeUpdate();
            }
            try (PreparedStatement alter = connection.prepareStatement(
                    "ALTER TABLE aster_conversation ADD COLUMN IF NOT EXISTS tenant_id VARCHAR(128) NOT NULL DEFAULT 'default'")) {
                alter.executeUpdate();
            }
            try (PreparedStatement alter = connection.prepareStatement(
                    "ALTER TABLE aster_conversation ADD INDEX IF NOT EXISTS idx_aster_conversation_tenant (tenant_id, updated_at)")) {
                alter.executeUpdate();
            }
        } catch (SQLException exception) {
            throw new IllegalStateException("failed to initialize conversation schema", exception);
        }
    }

    private Connection connection() throws SQLException {
        return DriverManager.getConnection(jdbcUrl, username, password);
    }

    private static SQLException sqlException(String message, Exception cause) {
        SQLException exception = new SQLException(message);
        exception.initCause(cause);
        return exception;
    }

    private static String shorten(String title) {
        if (title == null || title.trim().isEmpty()) return "New conversation";
        String value = title.trim();
        return value.length() <= 255 ? value : value.substring(0, 255);
    }
}
