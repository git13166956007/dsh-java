package db.migration;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.flywaydb.core.api.migration.BaseJavaMigration;
import org.flywaydb.core.api.migration.Context;

/** Renames legacy tables together, before any application stores are initialized. */
public class V2__Rename_legacy_tables extends BaseJavaMigration {
    @Override
    public void migrate(Context context) throws Exception {
        renameTables(context.getConnection());
    }

    public static void renameTables(Connection connection) throws Exception {
        List<String> legacy = new ArrayList<>();
        Set<String> existing = new HashSet<>();
        try (Statement statement = connection.createStatement();
             ResultSet result = statement.executeQuery(
                     "SELECT TABLE_NAME FROM information_schema.TABLES "
                     + "WHERE TABLE_SCHEMA = DATABASE() AND TABLE_TYPE = 'BASE TABLE'")) {
            while (result.next()) {
                String name = result.getString(1);
                existing.add(name);
                if (name.startsWith("dsh_")) legacy.add(name);
            }
        }
        legacy.sort(String::compareTo);
        List<String> renames = new ArrayList<>();
        for (String name : legacy) {
            String target = "aster_" + name.substring(4);
            if (existing.contains(target)) {
                throw new IllegalStateException("Cannot rename " + name + ": " + target + " already exists");
            }
            renames.add(quote(name) + " TO " + quote(target));
        }
        Map<String, Set<String>> indexes = new LinkedHashMap<>();
        try (Statement statement = connection.createStatement();
             ResultSet result = statement.executeQuery(
                     "SELECT DISTINCT TABLE_NAME, INDEX_NAME FROM information_schema.STATISTICS "
                     + "WHERE TABLE_SCHEMA = DATABASE()")) {
            while (result.next()) {
                String table = result.getString(1);
                if (table.startsWith("dsh_") || table.startsWith("aster_")) {
                    indexes.computeIfAbsent(table, ignored -> new HashSet<>()).add(result.getString(2));
                }
            }
        }
        Map<String, List<String>> indexRenames = new LinkedHashMap<>();
        for (var entry : indexes.entrySet()) {
            String table = entry.getKey();
            for (String name : entry.getValue()) {
                if (!name.contains("dsh")) continue;
                String target = name.replace("dsh", "aster");
                if (entry.getValue().contains(target)) {
                    throw new IllegalStateException("Cannot rename index " + name + ": " + target + " already exists on " + table);
                }
                String targetTable = table.startsWith("dsh_") ? "aster_" + table.substring(4) : table;
                indexRenames.computeIfAbsent(targetTable, ignored -> new ArrayList<>())
                        .add("RENAME INDEX " + quote(name) + " TO " + quote(target));
            }
        }
        try (Statement statement = connection.createStatement()) {
            // Rename all tables together, then rename indexes before stores initialize.
            if (!renames.isEmpty()) statement.execute("RENAME TABLE " + String.join(", ", renames));
            for (var entry : indexRenames.entrySet()) {
                statement.execute("ALTER TABLE " + quote(entry.getKey()) + " " + String.join(", ", entry.getValue()));
            }
        }
    }

    private static String quote(String identifier) {
        return "`" + identifier.replace("`", "``") + "`";
    }
}
