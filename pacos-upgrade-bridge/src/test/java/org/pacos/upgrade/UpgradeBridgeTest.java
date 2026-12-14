package org.pacos.upgrade;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

import org.hsqldb.jdbc.JDBCDataSource;
import org.junit.jupiter.api.AfterEach;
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
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

class UpgradeBridgeTest {
    private static final String PACOS_GROUP_ID = "org.pacos";
    private static final AppArtifact LEGACY_ENGINE = new AppArtifact(PACOS_GROUP_ID, "engine", "25.3.7");
    private static final AppArtifact LEGACY_CORE = new AppArtifact(PACOS_GROUP_ID, "pacos-core", "3.7.0");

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
}
