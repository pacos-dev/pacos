package org.pacos.upgrade;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.jar.JarOutputStream;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

import org.hsqldb.jdbc.JDBCDataSource;
import org.apache.commons.logging.Log;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.io.TempDir;
import org.pacos.config.jdbc.DataSourceLoader;
import org.pacos.config.property.WorkingDir;
import org.pacos.config.repository.PomDependencyResolver;
import org.springframework.boot.logging.DeferredLogFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.pacos.config.jdbc.ModuleJDBCService;
import org.pacos.config.jdbc.PacosJdbcService;
import org.pacos.config.repository.data.AppArtifact;
import org.pacos.config.repository.data.ModuleConfiguration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.anyString;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

class UpgradeBridgeTest {
    private static final String PACOS_GROUP_ID = "org.pacos";
    private static final AppArtifact LEGACY_ENGINE = new AppArtifact(PACOS_GROUP_ID, "engine", "25.3.7");
    private static final AppArtifact LEGACY_CORE = new AppArtifact(PACOS_GROUP_ID, "pacos-core", "3.7.0");

    @TempDir
    Path libDirectory;

    private JDBCDataSource dataSource;
    private ModuleJDBCService registry;
    private AppArtifact bridge;

    @BeforeEach
    void whenUpgradeIsStagedSetUpLegacyRows() throws Exception {
        dataSource = new JDBCDataSource();
        dataSource.setDatabase("jdbc:hsqldb:mem:" + UUID.randomUUID() + ";DB_CLOSE_DELAY=-1");
        dataSource.setUser("SA");
        new PacosJdbcService(dataSource).initDatabase();
        registry = new ModuleJDBCService(dataSource);
        String version = UpgradeBridge.loadTarget().version();
        bridge = new AppArtifact(PACOS_GROUP_ID, "pacos-upgrade-bridge", version);
        registry.saveModuleConfiguration(List.of(LEGACY_ENGINE, LEGACY_CORE, LEGACY_ENGINE, LEGACY_CORE, bridge));
        registry.saveSystemVersion(version);
    }

    @AfterEach
    void shutDownDatabase() throws SQLException {
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement("SHUTDOWN")) {
            statement.execute();
        }
    }

    @Test
    void whenBridgeActivatesThenItReplacesDuplicateLegacyRowsExactlyOnce() throws Exception {
        ModuleConfiguration target = UpgradeBridge.loadTarget();
        @SuppressWarnings("unchecked")
        Consumer<List<AppArtifact>> stage = mock(Consumer.class);

        assertTrue(UpgradeBridge.promote(dataSource, stage));
        assertFalse(UpgradeBridge.promote(dataSource, stage));

        verify(stage).accept(target.modules());
        List<AppArtifact> activeModules = registry.loadActiveModules();
        assertEquals(target.modules().size() - 1, activeModules.size());
        for (AppArtifact module : target.modules()) {
            if (module.artifactName().equals("engine")) {
                assertEquals(module, registry.loadEngineModule());
            } else {
                assertTrue(activeModules.contains(module));
            }
        }
        assertEquals(target.version(), registry.getInstalledSystemVersion());
    }

    @Test
    void whenArtifactStagingFailsThenLegacyModulesAndPendingBridgeStayActive() {
        Consumer<List<AppArtifact>> unavailable = artifacts -> {
            throw new IllegalStateException("Artifact is unavailable");
        };

        assertThrows(IllegalStateException.class, () -> UpgradeBridge.promote(dataSource, unavailable));

        assertEquals(LEGACY_ENGINE, registry.loadEngineModule());
        assertTrue(registry.loadActiveModules().containsAll(List.of(LEGACY_CORE, bridge)));
    }

    @Test
    void whenStagingFailsThenNextAttemptCanActivateTheTarget() throws Exception {
        Consumer<List<AppArtifact>> unavailable = artifacts -> {
            throw new IllegalStateException("Artifact is unavailable");
        };
        assertThrows(IllegalStateException.class, () -> UpgradeBridge.promote(dataSource, unavailable));

        assertTrue(UpgradeBridge.promote(dataSource, artifacts -> {}));

        assertEquals(UpgradeBridge.loadTarget().version(), registry.getInstalledSystemVersion());
        assertFalse(registry.loadActiveModules().contains(bridge));
    }

    @Test
    void whenNewerVersionAlreadyExistsThenStaleBridgeDoesNotStageItsTarget() throws Exception {
        registry.saveSystemVersion("3.9.0");
        @SuppressWarnings("unchecked")
        Consumer<List<AppArtifact>> stage = mock(Consumer.class);

        assertFalse(UpgradeBridge.promote(dataSource, stage));

        verifyNoInteractions(stage);
        assertEquals(LEGACY_ENGINE, registry.loadEngineModule());
    }

    @Test
    void whenLegacyVersionWasNotPersistedThenBridgeActivatesTargetAndVersionTogether() throws Exception {
        registry.saveSystemVersion("3.7.0");

        assertTrue(UpgradeBridge.promote(dataSource, artifacts -> {}));

        assertEquals(UpgradeBridge.loadTarget().version(), registry.getInstalledSystemVersion());
        assertFalse(registry.loadActiveModules().contains(bridge));
    }

    @Test
    void whenOlderVersionWasNotPersistedThenBridgeActivatesTargetAndVersionTogether() throws Exception {
        registry.saveSystemVersion("3.6.0");

        assertTrue(UpgradeBridge.promote(dataSource, artifacts -> {}));

        assertEquals(UpgradeBridge.loadTarget().version(), registry.getInstalledSystemVersion());
        assertFalse(registry.loadActiveModules().contains(bridge));
    }

    @Test
    void whenWritingTargetModulesFailsThenTheBridgeAndLegacyModulesAreRestored() {
        registry.saveSystemVersion("3.7.0");
        ModuleConfiguration invalid = new ModuleConfiguration(bridge.version(),
                List.of(LEGACY_ENGINE, LEGACY_CORE.forVersion(null)));
        UpgradeModuleConfiguration moduleConfiguration = new UpgradeModuleConfiguration(dataSource);

        assertThrows(SQLException.class, () -> moduleConfiguration.activate(invalid));

        assertEquals("3.7.0", registry.getInstalledSystemVersion());

        assertEquals(LEGACY_ENGINE, registry.loadEngineModule());
        assertTrue(registry.loadActiveModules().containsAll(List.of(LEGACY_CORE, bridge)));
    }
    @Test
    void whenPostProcessWithoutPendingUpgradeThenDoNotStageArtifacts() {
        registry.saveSystemVersion("3.9.0");
        var log = mock(Log.class);
        try (var loader = mockStatic(DataSourceLoader.class);
             var resolver = mockStatic(PomDependencyResolver.class)) {
            loader.when(DataSourceLoader::load).thenReturn(dataSource);
            newBridge(log).postProcessEnvironment(null, null);
            resolver.verifyNoInteractions();
            verifyNoInteractions(log);
            assertEquals(LEGACY_ENGINE, registry.loadEngineModule());
        }
    }

    @Test
    void whenPostProcessCannotReadStagedArchiveThenKeepLegacyModules() {
        var log = mock(Log.class);
        try (var loader = mockStatic(DataSourceLoader.class);
             var resolver = mockStatic(PomDependencyResolver.class);
             var working = mockStatic(WorkingDir.class)) {
            loader.when(DataSourceLoader::load).thenReturn(dataSource);
            working.when(WorkingDir::getLibPath).thenReturn(libDirectory);
            newBridge(log).postProcessEnvironment(null, null);
            verify(log).error(anyString(), any(Throwable.class));
            assertEquals(LEGACY_ENGINE, registry.loadEngineModule());
            assertTrue(registry.loadActiveModules().contains(bridge));
        }
    }

    @Test
    void whenPostProcessFindsArchiveWithoutManifestThenKeepLegacyModules() throws IOException {
        var modules = UpgradeBridge.loadTarget().modules();
        var artifact = libDirectory.resolve(modules.getFirst().getJarPath());
        Files.createDirectories(artifact.getParent());
        try (var output = new JarOutputStream(Files.newOutputStream(artifact))) {
            output.putNextEntry(new java.util.jar.JarEntry("content"));
            output.write(1);
            output.closeEntry();
        }
        var log = mock(Log.class);
        try (var loader = mockStatic(DataSourceLoader.class);
             var resolver = mockStatic(PomDependencyResolver.class);
             var working = mockStatic(WorkingDir.class)) {
            loader.when(DataSourceLoader::load).thenReturn(dataSource);
            working.when(WorkingDir::getLibPath).thenReturn(libDirectory);
            newBridge(log).postProcessEnvironment(null, null);
            verify(log).error(anyString(), any(Throwable.class));
            assertEquals(LEGACY_ENGINE, registry.loadEngineModule());
            assertTrue(registry.loadActiveModules().contains(bridge));
        }
    }

    private static UpgradeBridge newBridge(Log log) {
        var factory = mock(DeferredLogFactory.class);
        when(factory.getLog(UpgradeBridge.class)).thenReturn(log);
        return new UpgradeBridge(factory);
    }
}
