package org.pacos.core.component.token.service;

import java.sql.DriverManager;
import java.util.UUID;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationVersion;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ApiTokenPermissionsMigrationTest {

    @Test
    void whenUpgradeExistingTokensThenPreserveCredentialsAndUiPermissionsWithoutGrants() throws Exception {
        String url = "jdbc:hsqldb:mem:token_migration_" + UUID.randomUUID().toString().replace("-", "");
        String user = "SA";
        String password = "";
        try {
            Flyway.configure().dataSource(url, user, password)
                    .locations("classpath:db/migration/core")
                    .target(MigrationVersion.fromVersion("1.2026.12.08.17.45"))
                    .load().migrate();

            try (var connection = DriverManager.getConnection(url, user, password);
                 var statement = connection.createStatement()) {
                statement.executeUpdate("""
                        INSERT INTO APP_PERMISSION (KEY, LABEL, CATEGORY, DESCRIPTION)
                        VALUES ('migration.view', 'View', 'Test', '')
                        """);
                statement.executeUpdate("""
                        INSERT INTO APP_ROLE_PERMISSION (ROLE_ID, PERMISSION_ID)
                        SELECT 1, ID FROM APP_PERMISSION WHERE KEY = 'migration.view'
                        """);
                for (String status : new String[]{"ACTIVE", "REVOKED", "EXPIRED"}) {
                    try (var insert = connection.prepareStatement("""
                            INSERT INTO APP_API_TOKEN (NAME, TOKEN, STATUS, EXPIRED_ON,
                                CREATION_TIMESTAMP, UPDATE_TIMESTAMP, CREATED_BY, UPDATED_BY)
                            VALUES (?, ?, ?, DATE '2027-01-01', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0, 0)
                            """)) {
                        insert.setString(1, status);
                        insert.setString(2, "test-credential-" + status);
                        insert.setString(3, status);
                        insert.executeUpdate();
                    }
                }
            }

            Flyway.configure().dataSource(url, user, password)
                    .locations("classpath:db/migration/core").load().migrate();

            try (var connection = DriverManager.getConnection(url, user, password);
                 var statement = connection.createStatement()) {
                try (var tokens = statement.executeQuery("""
                        SELECT NAME, TOKEN, STATUS, EXPIRED_ON FROM APP_API_TOKEN ORDER BY NAME
                        """)) {
                    for (String status : new String[]{"ACTIVE", "EXPIRED", "REVOKED"}) {
                        assertTrue(tokens.next());
                        assertEquals(status, tokens.getString("NAME"));
                        assertEquals("test-credential-" + status, tokens.getString("TOKEN"));
                        assertEquals(status, tokens.getString("STATUS"));
                        assertEquals("2027-01-01", tokens.getDate("EXPIRED_ON").toString());
                    }
                    assertFalse(tokens.next());
                }
                try (var permissions = statement.executeQuery("""
                        SELECT p.PERMISSION_SCOPE FROM APP_PERMISSION p
                        JOIN APP_ROLE_PERMISSION r ON r.PERMISSION_ID = p.ID
                        WHERE p.KEY = 'migration.view' AND r.ROLE_ID = 1
                        """)) {
                    assertTrue(permissions.next());
                    assertEquals("UI", permissions.getString(1));
                    assertFalse(permissions.next());
                }
                try (var grants = statement.executeQuery("SELECT COUNT(*) FROM APP_API_TOKEN_PERMISSION")) {
                    assertTrue(grants.next());
                    assertEquals(0, grants.getInt(1));
                }
            }
        } finally {
            try (var connection = DriverManager.getConnection(url, user, password);
                 var statement = connection.createStatement()) {
                statement.execute("SHUTDOWN");
            }
        }
    }
}
