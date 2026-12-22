package org.pacos.core.system.service;

import javax.sql.DataSource;
import java.util.List;

import org.config.IntegrationTestContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.pacos.config.jdbc.ModuleJDBCService;
import org.pacos.config.repository.PomDependencyResolver;
import org.pacos.config.repository.data.AppArtifact;
import org.pacos.config.repository.data.ModuleConfiguration;
import org.pacos.core.component.registry.proxy.RegistryProxy;
import org.pacos.core.component.registry.service.RegistryName;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mockStatic;

@TestPropertySource(properties = "jdbc.url=jdbc:hsqldb:mem:system_update_atomic;DB_CLOSE_DELAY=-1")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class SystemUpdateTransactionIntegrationTest extends IntegrationTestContext {

    private static final String OLD_VERSION = "3.8.0-20261214.142551-1";
    private static final String NEW_VERSION = "3.8.0-20261214.195316-2";
    private static final AppArtifact OLD_ENGINE = new AppArtifact("org.pacos", "engine", "25.3.7-20261214.141956-1");
    private static final AppArtifact OLD_CORE = new AppArtifact("org.pacos", "pacos-core", "3.8.0-20261214.141956-1");
    private static final AppArtifact NEW_ENGINE = OLD_ENGINE.forVersion("25.3.7-20261214.195015-3");
    private static final AppArtifact NEW_CORE = OLD_CORE.forVersion("3.8.0-20261214.195015-3");
    private static final ModuleConfiguration UPDATE = new ModuleConfiguration(NEW_VERSION, List.of(NEW_ENGINE, NEW_CORE));

    @Autowired
    private DataSource dataSource;
    @Autowired
    private RegistryProxy registry;
    @Autowired
    private SystemUpdateService service;
    @Autowired
    @Qualifier("coreTransactionManager")
    private PlatformTransactionManager transactionManager;

    @BeforeEach
    void setUp() {
        new ModuleJDBCService(dataSource).saveInstallation(new ModuleConfiguration(OLD_VERSION, List.of(OLD_ENGINE, OLD_CORE)));
    }

    @Test
    void whenUpdateCommitsThenVersionAndModulesAreActivatedTogether() {
        try (MockedStatic<PomDependencyResolver> resolver = mockStatic(PomDependencyResolver.class)) {
            resolver.when(() -> PomDependencyResolver.resolveModules(UPDATE.modules())).thenAnswer(invocation -> {
                assertFalse(TransactionSynchronizationManager.isActualTransactionActive());
                return UPDATE.modules();
            });
            assertTrue(service.updateSystem(UPDATE).isToUpdate());
        }

        assertConfiguration(NEW_VERSION, NEW_ENGINE, NEW_CORE);
    }

    @Test
    void whenOuterTransactionRollsBackThenVersionAndModulesRemainUnchanged() {
        TransactionTemplate transaction = new TransactionTemplate(transactionManager);
        try (MockedStatic<PomDependencyResolver> resolver = mockStatic(PomDependencyResolver.class)) {
            resolver.when(() -> PomDependencyResolver.resolveModules(UPDATE.modules())).thenReturn(UPDATE.modules());
            assertThrows(IllegalStateException.class, () -> transaction.executeWithoutResult(status -> {
                service.updateSystem(UPDATE);
                throw new IllegalStateException("Simulated failure after module replacement");
            }));
        }

        assertConfiguration(OLD_VERSION, OLD_ENGINE, OLD_CORE);
    }

    private void assertConfiguration(String version, AppArtifact engine, AppArtifact core) {
        ModuleJDBCService jdbc = new ModuleJDBCService(dataSource);
        assertEquals(version, registry.readRegistryOrDefault(RegistryName.SYSTEM_VERSION, ""));
        assertEquals(version, jdbc.getInstalledSystemVersion());
        assertEquals(engine, jdbc.loadEngineModule());
        assertEquals(List.of(core), jdbc.loadActiveModules());
    }
}
