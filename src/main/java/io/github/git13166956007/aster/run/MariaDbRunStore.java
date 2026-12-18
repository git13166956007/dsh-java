package io.github.git13166956007.aster.run;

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

public class MariaDbRunStore implements RunStore {
    private final String jdbcUrl;
    private final String username;
    private final String password;

    public MariaDbRunStore(String jdbcUrl, String username, String password) {
        this.jdbcUrl = jdbcUrl;
        this.username = username;
        this.password = password;
        ensureSchema();
    }

    @Override
    public List<RunData> listRuns() throws SQLException {
        List<RunData> result = new ArrayList<RunData>();
        try (Connection connection = connection();
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT id, tenant_id, parent_run_id, kind, status, conversation_id, plan_id, step_id, agent_id, model_id, "
                             + "started_at, completed_at, error_text, output_text FROM aster_run WHERE tenant_id=? "
                             + "ORDER BY started_at DESC, id")) {
            statement.setString(1, TenantContext.get());
            try (ResultSet rows = statement.executeQuery()) {
                while (rows.next()) result.add(readRun(rows));
            }
        }
        return result;
    }

    @Override
    public List<RunEventData> listEvents(String runId) throws SQLException {
        List<RunEventData> result = new ArrayList<>();
        List<Integer> blockedItems = new ArrayList<>();
        try (Connection connection = connection();
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT event_seq,tenant_id,event_key,event_type,payload,created_at,end_at,content_in_blocks "
                             + "FROM aster_run_display_item WHERE tenant_id=? AND run_id=? ORDER BY event_seq")) {
            statement.setString(1, TenantContext.get());
            statement.setString(2, runId);
            try (ResultSet rows = statement.executeQuery()) {
                while (rows.next()) {
                    if (rows.getBoolean("content_in_blocks")) blockedItems.add(result.size());
                    result.add(new RunEventData(rows.getLong("event_seq"), rows.getString("tenant_id"), runId,
                            rows.getString("event_key"), rows.getString("event_type"), rows.getString("payload"),
                            instant(rows.getTimestamp("created_at")), rows.getTimestamp("end_at") == null
                                    ? null : rows.getTimestamp("end_at").toInstant()));
                }
            }
        }
        for (int index : blockedItems) {
            RunEventData item = result.get(index);
            result.set(index, new RunEventData(item.id(), item.tenantId(), item.runId(), item.eventKey(),
                    item.type(), String.join("", textBlocks(runId, item.id())), item.createdAt(), item.endAt()));
        }
        return result;
    }

    @Override
    public void saveRun(RunData run) throws SQLException {
        saveRun(run, false);
    }

    @Override
    public void createRun(RunData run) throws SQLException {
        saveRun(run, true);
    }

    private void saveRun(RunData run, boolean insertOnly) throws SQLException {
        try (Connection connection = connection();
             PreparedStatement statement = connection.prepareStatement(
                     "INSERT INTO aster_run (id, tenant_id, parent_run_id, kind, status, conversation_id, plan_id, step_id, agent_id, model_id, "
                             + "started_at, completed_at, error_text, output_text) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?) "
                             + (insertOnly ? "" : "ON DUPLICATE KEY UPDATE parent_run_id=VALUES(parent_run_id), kind=VALUES(kind), status=VALUES(status), "
                             + "conversation_id=VALUES(conversation_id), plan_id=VALUES(plan_id), step_id=VALUES(step_id), "
                             + "agent_id=VALUES(agent_id), model_id=VALUES(model_id), started_at=VALUES(started_at), "
                             + "completed_at=VALUES(completed_at), error_text=VALUES(error_text), output_text=VALUES(output_text)"))) {
            statement.setString(1, run.id());
            statement.setString(2, TenantContext.get());
            statement.setString(3, run.parentRunId());
            statement.setString(4, run.kind().value());
            statement.setString(5, run.status().value());
            statement.setString(6, run.conversationId());
            statement.setString(7, run.planId());
            statement.setString(8, run.stepId());
            statement.setString(9, run.agentId());
            statement.setString(10, run.modelId());
            statement.setTimestamp(11, Timestamp.from(run.startedAt()));
            setTimestamp(statement, 12, run.completedAt());
            statement.setString(13, run.error());
            statement.setString(14, run.output());
            statement.executeUpdate();
        }
    }

    @Override
    public boolean compareAndSetStatus(RunData expected, RunData next) throws SQLException {
        try (Connection connection = connection();
             PreparedStatement statement = connection.prepareStatement(
                     "UPDATE aster_run SET parent_run_id=?, kind=?, status=?, conversation_id=?, plan_id=?, step_id=?, "
                             + "agent_id=?, model_id=?, started_at=?, completed_at=?, error_text=?, output_text=? "
                             + "WHERE id=? AND tenant_id=? AND status=?")) {
            statement.setString(1, next.parentRunId());
            statement.setString(2, next.kind().value());
            statement.setString(3, next.status().value());
            statement.setString(4, next.conversationId());
            statement.setString(5, next.planId());
            statement.setString(6, next.stepId());
            statement.setString(7, next.agentId());
            statement.setString(8, next.modelId());
            statement.setTimestamp(9, Timestamp.from(next.startedAt()));
            setTimestamp(statement, 10, next.completedAt());
            statement.setString(11, next.error());
            statement.setString(12, next.output());
            statement.setString(13, expected.id());
            statement.setString(14, TenantContext.get());
            statement.setString(15, expected.status().value());
            return statement.executeUpdate() == 1;
        }
    }

    @Override
    public RunEventData compareAndSetStatusAndEvent(RunData expected, RunData next, RunEventData event)
            throws SQLException {
        RunEventSaveResult result = compareAndSetStatusAndEventResult(expected, next, event);
        return result == null ? null : result.event();
    }

    @Override
    public RunEventSaveResult compareAndSetStatusAndEventResult(RunData expected, RunData next, RunEventData event)
            throws SQLException {
        try (Connection connection = connection()) {
            connection.setAutoCommit(false);
            try {
                int updated;
                try (PreparedStatement statement = connection.prepareStatement(
                        "UPDATE aster_run SET parent_run_id=?, kind=?, status=?, conversation_id=?, plan_id=?, step_id=?, "
                               + "agent_id=?, model_id=?, started_at=?, completed_at=?, error_text=?, output_text=? "
                                + "WHERE id=? AND tenant_id=? AND status=?")) {
                    statement.setString(1, next.parentRunId());
                    statement.setString(2, next.kind().value());
                    statement.setString(3, next.status().value());
                    statement.setString(4, next.conversationId());
                    statement.setString(5, next.planId());
                    statement.setString(6, next.stepId());
                    statement.setString(7, next.agentId());
                    statement.setString(8, next.modelId());
                    statement.setTimestamp(9, Timestamp.from(next.startedAt()));
                    setTimestamp(statement, 10, next.completedAt());
                    statement.setString(11, next.error());
                    statement.setString(12, next.output());
                    statement.setString(13, expected.id());
                    statement.setString(14, TenantContext.get());
                    statement.setString(15, expected.status().value());
                    updated = statement.executeUpdate();
                }
                if (updated != 1) {
                    connection.rollback();
                    return null;
                }
                RunEventSaveResult saved = saveEventResult(connection, event);
                connection.commit();
                return saved;
            } catch (Exception exception) {
                connection.rollback();
                throw exception;
            }
        }
    }

    @Override
    public RunEventData saveEvent(RunEventData event) throws SQLException {
        return saveEventResult(event).event();
    }

    @Override
    public RunEventSaveResult saveEventResult(RunEventData event) throws SQLException {
        try (Connection connection = connection()) {
            connection.setAutoCommit(false);
            try {
                RunEventSaveResult result = saveEventResult(connection, event);
                connection.commit();
                return result;
            } catch (Exception exception) {
                connection.rollback();
                throw exception;
            }
        }
    }

    private RunEventSaveResult saveEventResult(Connection connection, RunEventData event) throws SQLException {
        String tenant = event.tenantId() == null ? TenantContext.get() : event.tenantId();
        boolean keyed = event.eventKey() != null && !event.eventKey().isBlank();
        long sequence;
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT id FROM aster_run WHERE id=? AND tenant_id=? FOR UPDATE")) {
            statement.setString(1, event.runId());
            statement.setString(2, tenant);
            try (ResultSet rows = statement.executeQuery()) {
                if (!rows.next()) throw new SQLException("unknown run: " + event.runId());
            }
        }
        if (keyed) {
            try (PreparedStatement statement = connection.prepareStatement(
                    "SELECT event_seq,tenant_id,event_key,event_type,payload,created_at FROM aster_run_display_item "
                            + "WHERE tenant_id=? AND run_id=? AND event_key=?")) {
                statement.setString(1, tenant);
                statement.setString(2, event.runId());
                statement.setString(3, event.eventKey());
                try (ResultSet rows = statement.executeQuery()) {
                    if (rows.next()) {
                        RunEventData existing = new RunEventData(rows.getLong("event_seq"),
                                rows.getString("tenant_id"), event.runId(), rows.getString("event_key"),
                                rows.getString("event_type"), rows.getString("payload"),
                                instant(rows.getTimestamp("created_at")));
                        return new RunEventSaveResult(verifyIdempotent(existing, event), false);
                    }
                }
            }
        }
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT COALESCE(MAX(event_seq),0)+1 FROM aster_run_display_item WHERE tenant_id=? AND run_id=?")) {
            statement.setString(1, tenant);
            statement.setString(2, event.runId());
            try (ResultSet rows = statement.executeQuery()) { rows.next(); sequence = rows.getLong(1); }
        }
        RunEventData saved = new RunEventData(sequence, tenant, event.runId(), event.eventKey(),
                event.type(), event.payload(), event.createdAt());
        try (PreparedStatement statement = connection.prepareStatement(
                "INSERT INTO aster_run_display_item "
                        + "(tenant_id,run_id,first_seq,event_seq,event_key,event_type,payload,created_at) "
                        + "VALUES (?,?,?,?,?,?,?,?)")) {
            statement.setString(1, tenant);
            statement.setString(2, event.runId());
            statement.setLong(3, sequence);
            statement.setLong(4, sequence);
            statement.setString(5, event.eventKey());
            statement.setString(6, event.type());
            statement.setString(7, event.payload());
            statement.setTimestamp(8, Timestamp.from(event.createdAt()));
            statement.executeUpdate();
        }
        return new RunEventSaveResult(saved, true);
    }

    @Override
    public RunEventData createTextItem(String runId, String type) throws SQLException {
        String tenant = TenantContext.get();
        try (Connection connection = connection()) {
            connection.setAutoCommit(false);
            try {
                try (PreparedStatement lock = connection.prepareStatement(
                        "SELECT 1 FROM aster_run WHERE tenant_id=? AND id=? FOR UPDATE")) {
                    lock.setString(1, tenant);
                    lock.setString(2, runId);
                    try (ResultSet rows = lock.executeQuery()) {
                        if (!rows.next()) throw new SQLException("unknown run: " + runId);
                    }
                }
                long sequence;
                try (PreparedStatement query = connection.prepareStatement(
                        "SELECT COALESCE(MAX(event_seq),0)+1 FROM aster_run_display_item WHERE tenant_id=? AND run_id=?")) {
                    query.setString(1, tenant);
                    query.setString(2, runId);
                    try (ResultSet rows = query.executeQuery()) { rows.next(); sequence = rows.getLong(1); }
                }
                Instant createdAt = Instant.now();
                try (PreparedStatement insert = connection.prepareStatement(
                        "INSERT INTO aster_run_display_item (tenant_id,run_id,first_seq,event_seq,event_type,payload,created_at,content_in_blocks) "
                                + "VALUES (?,?,?,?,?,NULL,?,1)")) {
                    insert.setString(1, tenant);
                    insert.setString(2, runId);
                    insert.setLong(3, sequence);
                    insert.setLong(4, sequence);
                    insert.setString(5, type);
                    insert.setTimestamp(6, Timestamp.from(createdAt));
                    insert.executeUpdate();
                }
                connection.commit();
                return new RunEventData(sequence, tenant, runId, null, type, "", createdAt);
            } catch (Exception failure) {
                connection.rollback();
                throw failure;
            }
        }
    }

    @Override
    public void saveTextBlock(String runId, long itemId, int blockIndex, String content) throws SQLException {
        if (blockIndex < 0 || content == null || content.getBytes(java.nio.charset.StandardCharsets.UTF_8).length > 16384)
            throw new IllegalArgumentException("invalid run text block");
        try (Connection connection = connection()) {
            connection.setAutoCommit(false);
            try {
                try (PreparedStatement statement = connection.prepareStatement(
                        "INSERT INTO aster_run_content_block (tenant_id,run_id,item_seq,block_index,content) "
                                + "SELECT tenant_id,run_id,event_seq,?,? FROM aster_run_display_item "
                                + "WHERE tenant_id=? AND run_id=? AND event_seq=? AND content_in_blocks=TRUE "
                                + "ON DUPLICATE KEY UPDATE content=VALUES(content)")) {
                    statement.setInt(1, blockIndex);
                    statement.setString(2, content);
                    statement.setString(3, TenantContext.get());
                    statement.setString(4, runId);
                    statement.setLong(5, itemId);
                    statement.executeUpdate();
                }
                try (PreparedStatement update = connection.prepareStatement(
                        "UPDATE aster_run_display_item SET end_at=?,created_at=created_at WHERE tenant_id=? AND run_id=? "
                                + "AND event_seq=? AND content_in_blocks=TRUE")) {
                    update.setTimestamp(1, Timestamp.from(Instant.now()));
                    update.setString(2, TenantContext.get());
                    update.setString(3, runId);
                    update.setLong(4, itemId);
                    if (update.executeUpdate() == 0) {
                        try (PreparedStatement exists = connection.prepareStatement(
                                "SELECT 1 FROM aster_run_display_item WHERE tenant_id=? AND run_id=? "
                                        + "AND event_seq=? AND content_in_blocks=TRUE")) {
                            exists.setString(1, TenantContext.get());
                            exists.setString(2, runId);
                            exists.setLong(3, itemId);
                            try (ResultSet rows = exists.executeQuery()) {
                                if (!rows.next()) throw new SQLException("unknown run text item");
                            }
                        }
                    }
                }
                connection.commit();
            } catch (SQLException | RuntimeException failure) {
                connection.rollback();
                throw failure;
            }
        }
    }

    @Override
    public List<String> textBlocks(String runId, long itemId) throws SQLException {
        List<String> blocks = new ArrayList<>();
        try (Connection connection = connection();
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT block_index,content FROM aster_run_content_block "
                             + "WHERE tenant_id=? AND run_id=? AND item_seq=? ORDER BY block_index")) {
            statement.setString(1, TenantContext.get());
            statement.setString(2, runId);
            statement.setLong(3, itemId);
            try (ResultSet rows = statement.executeQuery()) {
                while (rows.next()) {
                    if (rows.getInt(1) != blocks.size()) throw new SQLException("run text block sequence has a gap");
                    blocks.add(rows.getString(2));
                }
            }
        }
        return blocks;
    }

    @Override
    public void clearEvents(String runId) throws SQLException {
        try (Connection connection = connection()) {
            connection.setAutoCommit(false);
            try {
                for (String table : List.of("aster_run_content_block", "aster_run_display_item")) {
                    try (PreparedStatement delete = connection.prepareStatement(
                            "DELETE FROM " + table + " WHERE tenant_id=? AND run_id=?")) {
                        delete.setString(1, TenantContext.get());
                        delete.setString(2, runId);
                        delete.executeUpdate();
                    }
                }
                connection.commit();
            } catch (Exception exception) {
                connection.rollback();
                throw exception;
            }
        }
    }

    @Override
    public void interruptOrphanedChats() throws SQLException {
        List<String[]> orphans = new ArrayList<String[]>();
        try (Connection connection = connection();
             PreparedStatement query = connection.prepareStatement(
                     "SELECT tenant_id,id FROM aster_run WHERE kind=? AND status=?")) {
            query.setString(1, RunKind.CHAT.value());
            query.setString(2, RunStatus.RUNNING.value());
            try (ResultSet rows = query.executeQuery()) {
                while (rows.next()) orphans.add(new String[] { rows.getString(1), rows.getString(2) });
            }
        }
        String reason = "应用重启，运行已中断；已生成的内容已保留";
        for (String[] orphan : orphans) {
            try (Connection connection = connection()) {
                connection.setAutoCommit(false);
                try {
                    int updated;
                    try (PreparedStatement update = connection.prepareStatement(
                            "UPDATE aster_run SET status=?,completed_at=?,error_text=? "
                                    + "WHERE tenant_id=? AND id=? AND kind=? AND status=?")) {
                        update.setString(1, RunStatus.FAILED.value());
                        update.setTimestamp(2, Timestamp.from(Instant.now()));
                        update.setString(3, reason);
                        update.setString(4, orphan[0]);
                        update.setString(5, orphan[1]);
                        update.setString(6, RunKind.CHAT.value());
                        update.setString(7, RunStatus.RUNNING.value());
                        updated = update.executeUpdate();
                    }
                    if (updated == 1) saveEventResult(connection,
                            new RunEventData(0, orphan[0], orphan[1], "lifecycle:interrupted", "run_failed",
                                    reason, Instant.now()));
                    connection.commit();
                } catch (Exception exception) {
                    connection.rollback();
                    throw exception;
                }
            }
        }
    }

    private static RunEventData verifyIdempotent(RunEventData existing, RunEventData requested) {
        if (!java.util.Objects.equals(existing.type(), requested.type())
                || !java.util.Objects.equals(existing.payload(), requested.payload())) {
            throw new IllegalArgumentException("run event key was already used with different content: "
                    + requested.eventKey());
        }
        return existing;
    }

    private void ensureSchema() {
        try (Connection connection = connection();
             PreparedStatement statement = connection.prepareStatement(
                    "CREATE TABLE IF NOT EXISTS aster_run (id CHAR(36) NOT NULL PRIMARY KEY, parent_run_id CHAR(36) NULL, "
                            + "tenant_id VARCHAR(128) NOT NULL DEFAULT 'default', "
                             + "kind VARCHAR(32) NOT NULL, status VARCHAR(16) NOT NULL, conversation_id CHAR(36) NULL, "
                             + "plan_id VARCHAR(64) NULL, step_id VARCHAR(64) NULL, agent_id VARCHAR(64) NULL, model_id VARCHAR(64) NULL, "
                             + "started_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3), completed_at TIMESTAMP(3) NULL, error_text LONGTEXT NULL, "
                             + "output_text LONGTEXT NULL, INDEX idx_aster_run_parent (parent_run_id), INDEX idx_aster_run_plan (plan_id), "
                             + "INDEX idx_aster_run_conversation (conversation_id), INDEX idx_aster_run_started (started_at), "
                             + "INDEX idx_aster_run_tenant (tenant_id, started_at)) "
                             + "ENGINE=InnoDB DEFAULT CHARSET=utf8mb4")) {
            statement.executeUpdate();
        } catch (SQLException exception) {
            throw new IllegalStateException("failed to initialize run schema", exception);
        }
        try {
            addRunTenantColumn();
            preserveStartedAt();
        } catch (SQLException exception) {
            throw new IllegalStateException("failed to initialize run tenant schema", exception);
        }
        try (Connection connection = connection();
             PreparedStatement statement = connection.prepareStatement(
                     "CREATE TABLE IF NOT EXISTS aster_run_display_item ("
                             + "tenant_id VARCHAR(128) NOT NULL, run_id CHAR(36) NOT NULL, "
                             + "first_seq BIGINT NOT NULL, event_seq BIGINT NOT NULL, event_key VARCHAR(191) NULL, "
                             + "event_type VARCHAR(128) NOT NULL, payload LONGTEXT NULL, created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3), end_at TIMESTAMP(3) NULL, "
                             + "PRIMARY KEY (tenant_id, run_id, event_seq)) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4")) {
            statement.executeUpdate();
            try (PreparedStatement alter = connection.prepareStatement(
                    "ALTER TABLE aster_run_display_item ADD COLUMN IF NOT EXISTS end_at TIMESTAMP(3) NULL")) {
                alter.executeUpdate();
            }
            try (PreparedStatement alter = connection.prepareStatement(
                    "ALTER TABLE aster_run_display_item ADD COLUMN IF NOT EXISTS content_in_blocks BOOLEAN NOT NULL DEFAULT FALSE")) {
                alter.executeUpdate();
            }
            try (PreparedStatement alter = connection.prepareStatement(
                    "ALTER TABLE aster_run_display_item MODIFY COLUMN created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3)")) {
                alter.executeUpdate();
            }
        } catch (SQLException exception) {
            throw new IllegalStateException("failed to initialize run display schema", exception);
        }
        try (Connection connection = connection();
             PreparedStatement statement = connection.prepareStatement(
                     "CREATE TABLE IF NOT EXISTS aster_run_content_block ("
                             + "tenant_id VARCHAR(128) NOT NULL, run_id CHAR(36) NOT NULL, "
                             + "item_seq BIGINT NOT NULL, block_index INT NOT NULL, content TEXT NOT NULL, "
                             + "PRIMARY KEY (tenant_id,run_id,item_seq,block_index)) "
                             + "ENGINE=InnoDB DEFAULT CHARSET=utf8mb4")) {
            statement.executeUpdate();
        } catch (SQLException exception) {
            throw new IllegalStateException("failed to initialize run content blocks", exception);
        }
    }

    private void addRunTenantColumn() throws SQLException {
        try (Connection connection = connection();
             PreparedStatement statement = connection.prepareStatement(
                     "ALTER TABLE aster_run ADD COLUMN IF NOT EXISTS tenant_id VARCHAR(128) NOT NULL DEFAULT 'default'")) {
            statement.executeUpdate();
        }
        try (Connection connection = connection();
             PreparedStatement statement = connection.prepareStatement(
                     "ALTER TABLE aster_run ADD INDEX IF NOT EXISTS idx_aster_run_tenant (tenant_id, started_at)")) {
            statement.executeUpdate();
        }
    }

    private void preserveStartedAt() throws SQLException {
        try (Connection connection = connection();
             PreparedStatement check = connection.prepareStatement(
                     "SELECT EXTRA FROM information_schema.COLUMNS WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='aster_run' AND COLUMN_NAME='started_at'");
             ResultSet rows = check.executeQuery()) {
            if (rows.next() && rows.getString(1).toLowerCase(java.util.Locale.ROOT).contains("on update")) {
                try (PreparedStatement alter = connection.prepareStatement(
                        "ALTER TABLE aster_run MODIFY COLUMN started_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3)")) {
                    alter.executeUpdate();
                }
            }
        }
    }

    private RunData readRun(ResultSet rows) throws SQLException {
        return new RunData(rows.getString("id"), rows.getString("tenant_id"), rows.getString("parent_run_id"), RunKind.parse(rows.getString("kind")),
                RunStatus.parse(rows.getString("status")), rows.getString("conversation_id"), rows.getString("plan_id"),
                rows.getString("step_id"), rows.getString("agent_id"), rows.getString("model_id"),
                instant(rows.getTimestamp("started_at")), nullableInstant(rows.getTimestamp("completed_at")),
                rows.getString("error_text"), rows.getString("output_text"));
    }

    protected Connection connection() throws SQLException {
        return DriverManager.getConnection(jdbcUrl, username, password);
    }

    private static Instant instant(Timestamp timestamp) {
        return timestamp == null ? Instant.now() : timestamp.toInstant();
    }

    private static Instant nullableInstant(Timestamp timestamp) {
        return timestamp == null ? null : timestamp.toInstant();
    }

    private static void setTimestamp(PreparedStatement statement, int index, Instant value) throws SQLException {
        if (value == null) statement.setTimestamp(index, null);
        else statement.setTimestamp(index, Timestamp.from(value));
    }
}
