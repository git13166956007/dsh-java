package db.migration;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class LegacyTableRenameIntegrationTest {
    @Test
    void migratesRowsAndRefusesToOverwriteExistingTable() throws Exception {
        String url = System.getenv("ASTER_MIGRATION_TEST_DB_URL");
        assumeTrue(url != null && !url.isBlank(), "requires a dedicated disposable migration database");
        String user = System.getenv().getOrDefault("ASTER_MIGRATION_TEST_DB_USER", "aster");
        String password = System.getenv().getOrDefault("ASTER_MIGRATION_TEST_DB_PASSWORD", "aster-test");
        try (Connection connection = DriverManager.getConnection(url, user, password);
             Statement statement = connection.createStatement()) {
            try (ResultSet result = statement.executeQuery("SELECT COUNT(*) FROM information_schema.TABLES WHERE TABLE_SCHEMA=DATABASE()")) {
                result.next();
                assertEquals(0, result.getInt(1), "migration test database must be empty");
            }
            statement.execute("CREATE TABLE dsh_rename_fixture (id INT PRIMARY KEY)");
            statement.execute("CREATE INDEX idx_dsh_rename_fixture ON dsh_rename_fixture (id)");
            statement.execute("CREATE TABLE dsh_rename_child (id INT PRIMARY KEY, parent_id INT, "
                    + "CONSTRAINT fk_dsh_rename_child FOREIGN KEY (parent_id) REFERENCES dsh_rename_fixture (id) ON DELETE CASCADE)");
            statement.execute("INSERT INTO dsh_rename_fixture VALUES (7)");
            statement.execute("INSERT INTO dsh_rename_child VALUES (1,7)");
            statement.execute("CREATE TABLE aster_rename_fixture (id INT PRIMARY KEY)");
            assertThrows(IllegalStateException.class, () -> V2__Rename_legacy_tables.renameTables(connection));
            try (ResultSet result = statement.executeQuery("SELECT id FROM dsh_rename_fixture")) {
                assertTrue(result.next());
                assertEquals(7, result.getInt(1));
            }
            statement.execute("DROP TABLE aster_rename_fixture");
            Flyway.configure().dataSource(url, user, password).baselineOnMigrate(true)
                    .locations("classpath:db/migration").load().migrate();
            try (ResultSet result = statement.executeQuery("SELECT id FROM aster_rename_fixture")) {
                assertTrue(result.next());
                assertEquals(7, result.getInt(1));
            }
            try (ResultSet result = statement.executeQuery("SHOW INDEX FROM aster_rename_fixture WHERE Key_name = 'idx_aster_rename_fixture'")) {
                assertTrue(result.next());
            }
            try (ResultSet result = statement.executeQuery("SELECT DELETE_RULE FROM information_schema.REFERENTIAL_CONSTRAINTS "
                    + "WHERE CONSTRAINT_SCHEMA=DATABASE() AND CONSTRAINT_NAME='fk_aster_rename_child'")) {
                assertTrue(result.next());
                assertEquals("CASCADE", result.getString(1));
            }
            try (ResultSet result = statement.executeQuery("SELECT parent_id FROM aster_rename_child WHERE id=1")) {
                assertTrue(result.next());
                assertEquals(7, result.getInt(1));
            }
        }
    }
}
