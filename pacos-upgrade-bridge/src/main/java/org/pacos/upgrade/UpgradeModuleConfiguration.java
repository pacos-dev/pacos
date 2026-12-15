package org.pacos.upgrade;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.UUID;
import javax.sql.DataSource;

import org.pacos.config.repository.data.AppArtifact;
import org.pacos.config.repository.data.ModuleConfiguration;

/** Writes the cutover with JDBC because the running engine still provides the legacy module registry code. */
final class UpgradeModuleConfiguration {
    private static final String PENDING_BRIDGE = """
            WHERE REMOVED = FALSE AND GROUP_ID = 'org.pacos' AND ARTIFACT_NAME = 'pacos-upgrade-bridge'
            AND VERSION = ?
            AND EXISTS (SELECT 1 FROM APP_REGISTRY WHERE REGISTRY_NAME = 'SYSTEM_VERSION'
            AND VALUE IN ('3.6.0', '3.7.0', ?))
            """;

    private final DataSource dataSource;

    UpgradeModuleConfiguration(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    boolean isPending(String version) throws SQLException {
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement("SELECT ID FROM APP_MODULE " + PENDING_BRIDGE)) {
            bindVersion(statement, version);
            try (ResultSet matches = statement.executeQuery()) {
                return matches.next();
            }
        }
    }

    boolean activate(ModuleConfiguration target) throws SQLException {
        try (Connection connection = dataSource.getConnection()) {
            connection.setAutoCommit(false);
            try {
                if (!claimUpgrade(connection, target.version())) {
                    connection.rollback();
                    return false;
                }
                replaceModules(connection, target);
                storeSystemVersion(connection, target.version());
                connection.commit();
            } catch (SQLException | RuntimeException e) {
                try {
                    connection.rollback();
                } catch (SQLException rollbackFailure) {
                    e.addSuppressed(rollbackFailure);
                }
                throw e;
            }
            try (var statement = connection.createStatement()) {
                statement.execute("CHECKPOINT");
            } catch (SQLException failure) {
                throw new UpgradeDurabilityException(failure);
            }
            return true;
        }
    }

    private static void storeSystemVersion(Connection connection, String version) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "UPDATE APP_REGISTRY SET VALUE = ? WHERE REGISTRY_NAME = 'SYSTEM_VERSION'")) {
            statement.setString(1, version);
            if (statement.executeUpdate() != 1) {
                throw new SQLException("Missing installed system version");
            }
        }
    }

    /** Prevents starting the bootstrap engine when the target transaction already committed. */
    static final class UpgradeDurabilityException extends IllegalStateException {
        UpgradeDurabilityException(SQLException cause) {
            super("Cannot confirm durable upgrade activation", cause);
        }
    }

    private static boolean claimUpgrade(Connection connection, String version) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "UPDATE APP_MODULE SET REMOVED = TRUE " + PENDING_BRIDGE)) {
            bindVersion(statement, version);
            return statement.executeUpdate() > 0;
        }
    }

    private static void bindVersion(PreparedStatement statement, String version) throws SQLException {
        statement.setString(1, version);
        statement.setString(2, version);
    }

    @SuppressWarnings("java:S6912")
    private static void replaceModules(Connection connection, ModuleConfiguration target) throws SQLException {
        try (PreparedStatement deactivate = connection.prepareStatement(
                    "UPDATE APP_MODULE SET REMOVED = TRUE WHERE REMOVED = FALSE AND GROUP_ID = 'org.pacos'");
             PreparedStatement insert = connection.prepareStatement(
                    "INSERT INTO APP_MODULE (ID, REMOVED, GROUP_ID, ARTIFACT_NAME, VERSION) VALUES (?, FALSE, ?, ?, ?)")) {
            deactivate.executeUpdate();
            for (AppArtifact module : target.modules()) {
                insert.setString(1, UUID.randomUUID().toString());
                insert.setString(2, module.groupId());
                insert.setString(3, module.artifactName());
                insert.setString(4, module.version());
                insert.executeUpdate();
            }
        }
    }
}
