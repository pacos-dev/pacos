package org.pacos.core.component.workbench.service;

import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.Objects;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WorkbenchPreferenceMigrationTest {

    @Test
    void whenApplyMigrationToExistingUserSchemaThenEnforceIsolationAndCascade() throws Exception {
        String url = "jdbc:hsqldb:mem:workbench-" + UUID.randomUUID();
        try (Connection connection = DriverManager.getConnection(url, "SA", "")) {
            execute(connection, "CREATE TABLE APP_USER (id INTEGER PRIMARY KEY)");
            execute(connection, "INSERT INTO APP_USER VALUES (5)");
            execute(connection, "INSERT INTO APP_USER VALUES (6)");
            apply(connection, "V1_2026_12_07_19_00__workbench_preferences.sql");
            apply(connection, "V1_2026_12_07_19_10__workbench_view_preferences.sql");
            apply(connection, "V1_2026_12_07_19_00__workbench_preferences.sql");
            apply(connection, "V1_2026_12_07_19_10__workbench_view_preferences.sql");

            execute(connection, layout("one", 5, "database", ""));
            execute(connection, layout("two", 6, "database", ""));
            execute(connection, layout("three", 5, "database", "workspace"));
            execute(connection, view("one", 5, "editor", ""));
            execute(connection, view("two", 5, "editor", "document"));
            execute(connection, view("three", 6, "editor", ""));

            String duplicate = layout("duplicate", 5, "database", "");
            String duplicateView = view("duplicate", 5, "editor", "");
            assertThrows(SQLException.class, () -> execute(connection, duplicate));
            assertThrows(SQLException.class, () -> execute(connection, duplicateView));

            execute(connection, "DELETE FROM APP_USER WHERE id = 5");

            assertEquals(1, count(connection, "PACOS_WORKBENCH_PREFERENCE"));
            assertEquals(1, count(connection, "PACOS_WORKBENCH_VIEW_PREF"));
            execute(connection, "SHUTDOWN");
        }
    }

    private static String layout(String id, int userId, String plugin, String workspace) {
        return "INSERT INTO PACOS_WORKBENCH_PREFERENCE VALUES ('" + id + "', " + userId
                + ", '" + plugin + "', 'main', '" + workspace + "', 'revision', 1, '{}', CURRENT_TIMESTAMP)";
    }

    private static String view(String id, int userId, String view, String scope) {
        return "INSERT INTO PACOS_WORKBENCH_VIEW_PREF VALUES ('" + id + "', " + userId
                + ", 'database', 'main', '', '" + view + "', '" + scope + "', 'revision', 1, '{}', CURRENT_TIMESTAMP)";
    }

    private static void apply(Connection connection, String filename) throws Exception {
        String path = "/db/migration/core/" + filename;
        try (var stream = Objects.requireNonNull(WorkbenchPreferenceMigrationTest.class.getResourceAsStream(path))) {
            execute(connection, new String(stream.readAllBytes(), StandardCharsets.UTF_8));
        }
    }

    private static void execute(Connection connection, String sql) throws SQLException {
        try (var statement = connection.createStatement()) {
            statement.execute(sql);
        }
    }

    private static int count(Connection connection, String table) throws SQLException {
        try (var statement = connection.createStatement();
                var result = statement.executeQuery("SELECT COUNT(*) FROM " + table)) {
            assertTrue(result.next());
            return result.getInt(1);
        }
    }
}
