package org.pacos.core.component.tabsheet.service;

import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.Objects;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TabSheetStateMigrationTest {

    @Test
    void whenApplyMigrationThenEnforceNamespaceUniquenessAndOwnerCascade() throws Exception {
        try (Connection connection = DriverManager.getConnection("jdbc:hsqldb:mem:tabs-" + UUID.randomUUID(), "SA", "")) {
            execute(connection, "CREATE TABLE APP_USER (id INTEGER PRIMARY KEY)");
            execute(connection, "INSERT INTO APP_USER VALUES (5)");
            execute(connection, "INSERT INTO APP_USER VALUES (6)");
            applyMigration(connection);
            applyMigration(connection);

            execute(connection, insert("one", 5, "explorer", "files", ""));
            execute(connection, insert("two", 6, "explorer", "files", ""));
            execute(connection, insert("three", 5, "explorer", "files", "other"));
            execute(connection, insert("four", 5, "glogg", "files", ""));
            execute(connection, insert("five", 5, "explorer", "secondary", ""));
            String duplicate = insert("duplicate", 5, "explorer", "files", "");
            assertThrows(SQLException.class, () -> execute(connection, duplicate));

            execute(connection, "DELETE FROM APP_USER WHERE id = 5");
            try (var statement = connection.createStatement();
                    var result = statement.executeQuery("SELECT user_id FROM PACOS_TAB_SHEET_STATE")) {
                assertTrue(result.next());
                assertEquals(6, result.getInt(1));
                assertFalse(result.next());
            }
            execute(connection, "SHUTDOWN");
        }
    }

    private static String insert(String id, int userId, String plugin, String sheet, String scope) {
        return "INSERT INTO PACOS_TAB_SHEET_STATE VALUES ('" + id + "', " + userId
                + ", '" + plugin + "', '" + sheet + "', '" + scope + "', 'revision', 1, '{}', CURRENT_TIMESTAMP)";
    }

    private static void applyMigration(Connection connection) throws Exception {
        String path = "/db/migration/core/V1_2026_12_08_17_45__tab_sheet_state.sql";
        try (var stream = Objects.requireNonNull(TabSheetStateMigrationTest.class.getResourceAsStream(path))) {
            execute(connection, new String(stream.readAllBytes(), StandardCharsets.UTF_8));
        }
    }

    private static void execute(Connection connection, String sql) throws SQLException {
        try (var statement = connection.createStatement()) {
            statement.execute(sql);
        }
    }
}
