package io.github.git13166956007.aster.security;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.LinkedHashSet;
import java.util.Optional;
import java.util.Set;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/** MariaDB-backed API key store with SHA-256 hashing and tenant binding. */
public final class MariaDbApiKeyStore implements ApiKeyStore {
    private final String jdbcUrl;
    private final String username;
    private final String password;
    private final ObjectMapper objectMapper;

    public MariaDbApiKeyStore(String jdbcUrl, String username, String password, ObjectMapper objectMapper) {
        this.jdbcUrl = jdbcUrl;
        this.username = username;
        this.password = password;
        this.objectMapper = objectMapper;
        ensureSchema();
    }

    @Override
    public void register(String apiKey, Principal principal) {
        try (Connection connection = connection();
             PreparedStatement statement = connection.prepareStatement(
                     "INSERT INTO aster_api_key (key_hash, user_id, tenant_id, roles_json) VALUES (?, ?, ?, ?) "
                             + "ON DUPLICATE KEY UPDATE user_id=VALUES(user_id), tenant_id=VALUES(tenant_id), "
                             + "roles_json=VALUES(roles_json), enabled=TRUE")) {
            statement.setString(1, sha256(apiKey));
            statement.setString(2, principal.userId());
            statement.setString(3, principal.tenantId());
            statement.setString(4, objectMapper.writeValueAsString(principal.roles()));
            statement.executeUpdate();
        } catch (SQLException exception) {
            throw new IllegalStateException("failed to register API key", exception);
        }
    }

    @Override
    public Optional<Principal> authenticate(String apiKey) {
        if (apiKey == null || apiKey.isBlank()) return Optional.empty();
        try (Connection connection = connection();
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT user_id, tenant_id, roles_json FROM aster_api_key WHERE key_hash=? AND enabled=TRUE")) {
            statement.setString(1, sha256(apiKey));
            try (ResultSet rows = statement.executeQuery()) {
                if (!rows.next()) return Optional.empty();
                Set<String> roles = parseRoles(rows.getString("roles_json"));
                return Optional.of(new Principal(rows.getString("user_id"), rows.getString("tenant_id"), roles));
            }
        } catch (SQLException exception) {
            throw new IllegalStateException("failed to authenticate API key", exception);
        }
    }

    @Override
    public boolean isEmpty() {
        try (Connection connection = connection();
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT 1 FROM aster_api_key WHERE enabled=TRUE LIMIT 1");
             ResultSet rows = statement.executeQuery()) {
            return !rows.next();
        } catch (SQLException exception) {
            return false;
        }
    }

    public boolean revoke(String apiKey) throws SQLException {
        try (Connection connection = connection();
             PreparedStatement statement = connection.prepareStatement(
                     "UPDATE aster_api_key SET enabled=FALSE WHERE key_hash=?")) {
            statement.setString(1, sha256(apiKey));
            return statement.executeUpdate() > 0;
        }
    }

    public void close() { }

    private void ensureSchema() {
        try (Connection connection = connection();
             PreparedStatement statement = connection.prepareStatement(
                     "CREATE TABLE IF NOT EXISTS aster_api_key ("
                             + "key_hash CHAR(64) NOT NULL PRIMARY KEY, "
                             + "user_id VARCHAR(128) NOT NULL, "
                             + "tenant_id VARCHAR(128) NOT NULL DEFAULT 'default', "
                             + "roles_json TEXT NOT NULL DEFAULT '[]', "
                             + "enabled BOOLEAN NOT NULL DEFAULT TRUE, "
                             + "created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3), "
                             + "updated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3), "
                             + "INDEX idx_aster_api_key_tenant (tenant_id, enabled)) "
                             + "ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci")) {
            statement.executeUpdate();
        } catch (SQLException exception) {
            throw new IllegalStateException("failed to initialize aster_api_key table", exception);
        }
    }

    private Set<String> parseRoles(String json) {
        if (json == null || json.isBlank()) return Set.of();
        try {
            Set<String> result = new LinkedHashSet<String>();
            JsonNode node = objectMapper.readTree(json);
            if (node.isArray()) {
                for (JsonNode item : node) result.add(item.asString());
            }
            return result;
        } catch (Exception exception) {
            return Set.of();
        }
    }

    private Connection connection() throws SQLException {
        return DriverManager.getConnection(jdbcUrl, username, password);
    }

    static String sha256(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hashed = digest.digest(value.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(64);
            for (byte b : hashed) {
                hex.append(Character.forDigit((b >> 4) & 0xf, 16));
                hex.append(Character.forDigit(b & 0xf, 16));
            }
            return hex.toString();
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 unavailable", exception);
        }
    }
}
