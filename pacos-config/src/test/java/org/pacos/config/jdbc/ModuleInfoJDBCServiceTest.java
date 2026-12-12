package org.pacos.config.jdbc;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;
import org.pacos.config.property.ApplicationProperties;
import org.pacos.config.repository.data.AppArtifact;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@Isolated("Shares JVM-wide system properties or other global test resources; keep isolated during parallel runs.")
class ModuleInfoJDBCServiceTest {
    private String originalEnvironment;

    @BeforeEach
    void useTestEnvironment() {
        originalEnvironment = System.getProperty("pacos.environment");
        System.setProperty("pacos.environment", "test");
        ApplicationProperties.reloadProperties();
    }

    @AfterEach
    void restoreEnvironment() {
        restoreSystemProperty("pacos.environment", originalEnvironment);
        ApplicationProperties.reloadProperties();
    }

    private static void restoreSystemProperty(String name, String value) {
        if (value == null) {
            System.clearProperty(name);
        } else {
            System.setProperty(name, value);
        }
    }


    @Test
    void whenTableExistsThenReturnTrue() {
        //given
        ModuleJDBCService jdbcService = new ModuleJDBCService(DataSourceLoader.load());
        //then
        assertTrue(jdbcService.tableExists());
    }


    @Test
    void whenCreateSchemaThenTableFormModuleAreCreated() {
        //given
        ModuleJDBCService jdbcService = new ModuleJDBCService(DataSourceLoader.load());
        //when
        new PacosJdbcService(DataSourceLoader.load()).initDatabase();
        //then
        assertTrue(jdbcService.tableExists());
    }

    @Test
    void whenSaveCurrentVersionOfPacosThenIsStoredInDb() throws SQLException {
        DataSource dataSource = DataSourceLoader.load();
        ModuleJDBCService jdbcService = new ModuleJDBCService(dataSource);
        PacosJdbcService pacosJdbcService = new PacosJdbcService(dataSource);
        pacosJdbcService.initDatabase();
        //when
        jdbcService.saveSystemVersion("1.0.0");
        //then
        try (ResultSet resultSet = executeQuery(jdbcService.getDataSource())) {
            resultSet.next();
            assertEquals("1.0.0", resultSet.getString("VALUE"));
        }
    }

    @Test
    void whenSavePacosConfigurationThenEngineFound() {
        AppArtifact engine = new AppArtifact("org.pacos", "engine", "1.0");
        AppArtifact module = new AppArtifact("org.pacos", "pacos-core", "1.0");
        List<AppArtifact> moduleDTOList = List.of(engine, module);
        ModuleJDBCService jdbcService = new ModuleJDBCService(DataSourceLoader.load());
        //when
        jdbcService.saveModuleConfiguration(moduleDTOList);
        //then
        AppArtifact engineApp = jdbcService.loadEngineModule();
        assertNotNull(engineApp);
        assertEquals(engine.artifactName(), engineApp.artifactName());
    }

    @Test
    void whenReplacingModulesWithAutoCommitDisabledThenOnlyNewVersionsAreActive() throws SQLException {
        ModuleJDBCService jdbcService = moduleServiceWithoutAutoCommit();
        AppArtifact engine = new AppArtifact("org.pacos", "engine", "25.3.3");
        AppArtifact core = new AppArtifact("org.pacos", "pacos-core", "3.6.0");
        AppArtifact newEngine = engine.forVersion("25.3.7");
        AppArtifact newCore = core.forVersion("3.7.0");
        jdbcService.saveModuleConfiguration(List.of(engine, core));

        jdbcService.saveModuleConfiguration(List.of(newEngine, newCore));

        assertEquals(newEngine, jdbcService.loadEngineModule());
        assertEquals(List.of(newCore), jdbcService.loadActiveModules());
    }

    @Test
    void whenReplacingModulesFailsThenPreviousVersionsRemainActive() {
        ModuleJDBCService jdbcService = new ModuleJDBCService(DataSourceLoader.load());
        AppArtifact engine = new AppArtifact("org.pacos", "engine", "25.3.3");
        AppArtifact core = new AppArtifact("org.pacos", "pacos-core", "3.6.0");
        jdbcService.saveModuleConfiguration(List.of(engine, core));
        List<AppArtifact> invalidModules = List.of(engine.forVersion("25.3.7"), core.forVersion(null));

        assertThrows(PacosJDBCException.class, () -> jdbcService.saveModuleConfiguration(invalidModules));

        assertEquals(engine, jdbcService.loadEngineModule());
        assertEquals(List.of(core), jdbcService.loadActiveModules());
    }

    private ModuleJDBCService moduleServiceWithoutAutoCommit() throws SQLException {
        DataSource dataSource = DataSourceLoader.load();
        DataSource nonAutoCommitDataSource = mock(DataSource.class);
        when(nonAutoCommitDataSource.getConnection()).thenAnswer(invocation -> {
            Connection connection = dataSource.getConnection();
            connection.setAutoCommit(false);
            return connection;
        });
        return new ModuleJDBCService(nonAutoCommitDataSource);
    }

    private ResultSet executeQuery(DataSource dataSource) {
        try (Connection connection = dataSource.getConnection();
             Statement statement = connection.createStatement()
        ) {
            return statement.executeQuery("SELECT * FROM APP_REGISTRY WHERE REGISTRY_NAME = 'SYSTEM_VERSION'");
        } catch (SQLException e) {
            throw new RuntimeException(e);
        }
    }
}
