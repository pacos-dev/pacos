package org.pacos.config.jdbc;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.pacos.config.repository.data.AppArtifact;
import org.pacos.config.repository.data.ModuleConfiguration;

public class ModuleJDBCService extends AbstractArtifactJDBC {

    private static final String DEACTIVATE_MODULES = "UPDATE APP_MODULE SET REMOVED=true";
    private static final String INSERT_MODULE = "INSERT INTO APP_MODULE (ID,REMOVED,GROUP_ID,ARTIFACT_NAME" +
            ",VERSION) VALUES (?,?,?,?,?)";

    private static final String SELECT_MODULES =
            "SELECT DISTINCT GROUP_ID, ARTIFACT_NAME, VERSION FROM APP_MODULE WHERE REMOVED=FALSE AND GROUP_ID='org.pacos'";
    private static final String SELECT_ENGINE = SELECT_MODULES + " AND ARTIFACT_NAME='engine'";
    private static final String SELECT_ACTIVE_MODULES = SELECT_MODULES + " AND ARTIFACT_NAME!='engine'";

    public ModuleJDBCService(DataSource dataSource) {
        super(dataSource);
    }

    public AppArtifact loadEngineModule() {
        try (ResultSet resultSet = executeQuery(SELECT_ENGINE)) {
            if (resultSet.next()) {
                AppArtifact engine = mapLibraryFromResultSet(resultSet);
                if (resultSet.next()) {
                    throw new IllegalStateException("Multiple active versions of org.pacos:engine in APP_MODULE");
                }
                return engine;
            }
            return null;
        } catch (SQLException e) {
            throw new PacosJDBCException(e);
        }
    }

    public List<AppArtifact> loadActiveModules() {
        List<AppArtifact> modules = getAppArtifacts(SELECT_ACTIVE_MODULES);
        Set<String> names = new HashSet<>();
        for (AppArtifact module : modules) {
            if (!names.add(module.artifactName())) {
                throw new IllegalStateException("Multiple active versions of org.pacos:"
                        + module.artifactName() + " in APP_MODULE");
            }
        }
        return modules;
    }

    public void saveModuleConfiguration(List<AppArtifact> modules) {
        try (Connection connection = getDataSource().getConnection()) {
            saveModuleConfiguration(connection, modules);
        } catch (SQLException e) {
            throw new PacosJDBCException(e);
        }
    }

    private static void saveModuleConfiguration(Connection connection, List<AppArtifact> modules) throws SQLException {
        connection.setAutoCommit(false);
        try {
            replaceActiveModules(modules, connection);
            connection.commit();
        } catch (SQLException | RuntimeException e) {
            rollback(connection, e);
            throw e;
        }
    }

    private static void rollback(Connection connection, Exception failure) {
        try {
            connection.rollback();
        } catch (SQLException rollbackFailure) {
            failure.addSuppressed(rollbackFailure);
        }
    }

    @Override
    String getTableName() {
        return "APP_MODULE";
    }

    /**
     * Replaces the active module records using a caller-owned transaction.
     * The caller is responsible for committing or rolling back and closing the connection.
     */
    public static void replaceActiveModules(List<AppArtifact> modules, Connection connection) throws SQLException {
        try (PreparedStatement deactivate = connection.prepareStatement(DEACTIVATE_MODULES);
             PreparedStatement preparedStatement = connection.prepareStatement(INSERT_MODULE)) {
            deactivate.executeUpdate();
            for (AppArtifact m : modules) {
                storeModule(m, preparedStatement);
            }
        }
    }

    /** Activates a freshly downloaded engine configuration and its version in one transaction. */
    public void saveInstallation(ModuleConfiguration configuration) {
        try (Connection connection = getDataSource().getConnection()) {
            saveInstallation(connection, configuration);
        } catch (SQLException failure) {
            throw new PacosJDBCException(failure);
        }
    }

    private static void saveInstallation(Connection connection, ModuleConfiguration configuration) throws SQLException {
        connection.setAutoCommit(false);
        try {
            replaceActiveModules(configuration.modules(), connection);
            storeSystemVersion(connection, configuration.version());
            connection.commit();
        } catch (SQLException | RuntimeException failure) {
            rollback(connection, failure);
            throw failure;
        }
    }

    public void saveSystemVersion(String version) {
        try (Connection connection = getDataSource().getConnection()) {
            storeSystemVersion(connection, version);
        } catch (SQLException failure) {
            throw new PacosJDBCException(failure);
        }
    }

    private static void storeSystemVersion(Connection connection, String version) throws SQLException {
        try (PreparedStatement update = connection.prepareStatement(
                "UPDATE APP_REGISTRY SET VALUE=? WHERE REGISTRY_NAME='SYSTEM_VERSION'")) {
            update.setString(1, version);
            if (update.executeUpdate() != 0) {
                return;
            }
        }
        try (PreparedStatement insert = connection.prepareStatement(
                "INSERT INTO APP_REGISTRY(REGISTRY_NAME,VALUE) VALUES ('SYSTEM_VERSION',?)")) {
            insert.setString(1, version);
            insert.executeUpdate();
        }
    }

    public String getInstalledSystemVersion() {
        String query = "SELECT VALUE FROM APP_REGISTRY WHERE REGISTRY_NAME='SYSTEM_VERSION'";
        try (ResultSet resultSet = executeQuery(query)) {
            if (resultSet.next()) {
                return resultSet.getString(1);
            }
            return null;
        } catch (SQLException e) {
            return null;
        }
    }

    private static void storeModule(AppArtifact m, PreparedStatement preparedStatement) throws SQLException {
        preparedStatement.setString(1, UUID.randomUUID().toString());
        preparedStatement.setBoolean(2, false);
        preparedStatement.setString(3, m.groupId());
        preparedStatement.setString(4, m.artifactName());
        preparedStatement.setString(5, m.version());
        preparedStatement.execute();
    }


}



