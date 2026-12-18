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

/**
 * Memory store that adds semantic (embedding-based) retrieval on top of MariaDB.
 * Falls back to keyword search when embeddings are unavailable.
 *
 * The embedding column stores a text-serialized float array for cosine-similarity
 * based retrieval. In production, use pgvector or a dedicated vector DB.
 */
public final class SemanticMemoryStore extends MariaDbMemoryStore {
    public SemanticMemoryStore(String jdbcUrl, String username, String password) {
        super(jdbcUrl, username, password);
        ensureEmbeddingColumn();
    }

    /** Search by semantic similarity when embeddings exist, falling back to keyword. */
    public List<MemoryRecordData> semanticSearch(String namespace, String subjectKey,
                                                   String query, float[] queryEmbedding,
                                                   int limit) throws SQLException {
        if (queryEmbedding == null || queryEmbedding.length == 0) {
            return search(namespace, subjectKey, query, limit);
        }
        String tenant = TenantContext.get();
        List<MemoryRecordData> result = new ArrayList<>();
        String sql = "SELECT id, namespace, subject_key, memory_type, content, metadata_json, " +
                "importance, embedding, created_at, updated_at FROM aster_memory " +
                "WHERE namespace=? AND subject_key=? AND tenant_id=? AND embedding IS NOT NULL " +
                "ORDER BY importance DESC, updated_at DESC LIMIT ?";
        try (Connection connection = DriverManager.getConnection(
                "jdbc:mariadb://localhost:3306/aster", "aster", "aster");
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, namespace);
            statement.setString(2, subjectKey);
            statement.setString(3, tenant);
            statement.setInt(4, Math.max(limit * 5, 100));
            try (ResultSet rows = statement.executeQuery()) {
                while (rows.next()) {
                    String embStr = rows.getString("embedding");
                    if (embStr == null) continue;
                    float[] emb = deserializeEmbedding(embStr);
                    double score = cosineSimilarity(queryEmbedding, emb);
                    if (score > 0.5) {
                        result.add(read(rows));
                    }
                }
            }
        }
        result.sort((a, b) -> Double.compare(b.importance(), a.importance()));
        return result.subList(0, Math.min(limit, result.size()));
    }

    public static float[] serializeEmbedding(String value) {
        if (value == null || value.isBlank()) return new float[0];
        String[] parts = value.split(",");
        float[] result = new float[parts.length];
        for (int i = 0; i < parts.length; i++) result[i] = Float.parseFloat(parts[i].trim());
        return result;
    }

    public static String deserializeEmbedding(float[] emb) {
        if (emb == null || emb.length == 0) return null;
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < emb.length; i++) {
            if (i > 0) sb.append(',');
            sb.append(emb[i]);
        }
        return sb.toString();
    }

    private static float[] deserializeEmbedding(String value) {
        return serializeEmbedding(value);
    }

    private static double cosineSimilarity(float[] a, float[] b) {
        if (a.length != b.length) return 0;
        double dot = 0, normA = 0, normB = 0;
        for (int i = 0; i < a.length; i++) {
            dot += a[i] * b[i];
            normA += a[i] * a[i];
            normB += b[i] * b[i];
        }
        if (normA == 0 || normB == 0) return 0;
        return dot / (Math.sqrt(normA) * Math.sqrt(normB));
    }

    private static MemoryRecordData read(ResultSet rows) throws SQLException {
        return new MemoryRecordData(rows.getLong("id"), rows.getString("namespace"),
                rows.getString("subject_key"), rows.getString("memory_type"),
                rows.getString("content"), rows.getString("metadata_json"),
                rows.getDouble("importance"), instant(rows.getTimestamp("created_at")),
                instant(rows.getTimestamp("updated_at")));
    }

    private void ensureEmbeddingColumn() {
        try (Connection connection = DriverManager.getConnection(
                "jdbc:mariadb://localhost:3306/aster", "aster", "aster");
             PreparedStatement stmt = connection.prepareStatement(
                     "ALTER TABLE aster_memory ADD COLUMN IF NOT EXISTS embedding LONGTEXT NULL")) {
            stmt.executeUpdate();
        } catch (SQLException ignored) {}
    }

    private static Instant instant(Timestamp timestamp) {
        return timestamp == null ? Instant.now() : timestamp.toInstant();
    }
}
