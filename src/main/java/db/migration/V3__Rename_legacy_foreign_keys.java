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

/** Keeps the foreign key definition while replacing its legacy constraint name. */
public class V3__Rename_legacy_foreign_keys extends BaseJavaMigration {
    @Override
    public void migrate(Context context) throws Exception {
        renameForeignKeys(context.getConnection());
    }

    public static void renameForeignKeys(Connection connection) throws Exception {
        Map<String, ForeignKey> keys = new LinkedHashMap<>();
        Set<String> names = new HashSet<>();
        String sql = "SELECT r.TABLE_NAME,r.CONSTRAINT_NAME,r.REFERENCED_TABLE_NAME,r.UPDATE_RULE,r.DELETE_RULE,"
                + "k.COLUMN_NAME,k.REFERENCED_COLUMN_NAME FROM information_schema.REFERENTIAL_CONSTRAINTS r "
                + "JOIN information_schema.KEY_COLUMN_USAGE k ON k.CONSTRAINT_SCHEMA=r.CONSTRAINT_SCHEMA "
                + "AND k.TABLE_NAME=r.TABLE_NAME AND k.CONSTRAINT_NAME=r.CONSTRAINT_NAME "
                + "WHERE r.CONSTRAINT_SCHEMA=DATABASE() ORDER BY r.TABLE_NAME,r.CONSTRAINT_NAME,k.ORDINAL_POSITION";
        try (Statement statement = connection.createStatement(); ResultSet result = statement.executeQuery(sql)) {
            while (result.next()) {
                String table = result.getString(1), name = result.getString(2);
                names.add(name);
                if (!table.startsWith("aster_") || !name.contains("dsh")) continue;
                String id = table + "\0" + name;
                ForeignKey key = keys.get(id);
                if (key == null) {
                    key = new ForeignKey(table, name, result.getString(3), rule(result.getString(4)), rule(result.getString(5)));
                    keys.put(id, key);
                }
                key.columns.add(quote(result.getString(6)));
                key.referencedColumns.add(quote(result.getString(7)));
            }
        }
        for (ForeignKey key : keys.values()) {
            if (names.contains(key.newName())) {
                throw new IllegalStateException("Cannot rename foreign key " + key.name + ": " + key.newName() + " already exists");
            }
        }
        try (Statement statement = connection.createStatement()) {
            for (ForeignKey key : keys.values()) {
                statement.execute("ALTER TABLE " + quote(key.table) + " DROP FOREIGN KEY " + quote(key.name)
                        + ", ADD CONSTRAINT " + quote(key.newName()) + " FOREIGN KEY (" + String.join(",", key.columns)
                        + ") REFERENCES " + quote(key.referencedTable) + " (" + String.join(",", key.referencedColumns)
                        + ") ON UPDATE " + key.updateRule + " ON DELETE " + key.deleteRule);
            }
        }
    }

    private static String quote(String value) { return "`" + value.replace("`", "``") + "`"; }
    private static String rule(String value) {
        if (!Set.of("RESTRICT", "CASCADE", "SET NULL", "NO ACTION").contains(value)) {
            throw new IllegalStateException("Unsupported foreign key rule: " + value);
        }
        return value;
    }

    private static final class ForeignKey {
        final String table, name, referencedTable, updateRule, deleteRule;
        final List<String> columns = new ArrayList<>(), referencedColumns = new ArrayList<>();
        ForeignKey(String table, String name, String referencedTable, String updateRule, String deleteRule) {
            this.table = table; this.name = name; this.referencedTable = referencedTable;
            this.updateRule = updateRule; this.deleteRule = deleteRule;
        }
        String newName() { return name.replace("dsh", "aster"); }
    }
}
