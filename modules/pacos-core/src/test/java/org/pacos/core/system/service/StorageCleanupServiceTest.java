package org.pacos.core.system.service;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CompletionException;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.pacos.base.session.UserSession;
import org.pacos.config.jdbc.ModuleJDBCService;
import org.pacos.config.property.WorkingDir;
import org.pacos.config.repository.data.AppArtifact;
import org.pacos.core.component.plugin.proxy.PluginProxy;
import org.pacos.core.component.security.SystemPermissions;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

class StorageCleanupServiceTest {

    @TempDir
    Path root;

    private final ModuleJDBCService modules = mock(ModuleJDBCService.class);
    private final PluginProxy plugins = mock(PluginProxy.class, RETURNS_DEEP_STUBS);
    private final AutoUpdateService updates = new AutoUpdateService(null, null, null, null, Runnable::run);
    private final StorageCleanupService service = new StorageCleanupService(modules, plugins, updates);
    private final AppArtifact engine = new AppArtifact("org.pacos", "engine", "3.9.0");

    @BeforeEach
    void setUp() {
        when(modules.loadEngineModule()).thenReturn(engine);
        when(modules.loadActiveModules()).thenReturn(List.of());
        when(plugins.getPluginService().findNotRemovedPlugin()).thenReturn(List.of());
    }

    @Test
    void whenInspectThenReportObsoleteAndTotalBytes() throws Exception {
        try (var working = mockStatic(WorkingDir.class)) {
            working.when(WorkingDir::getLibPath).thenReturn(root);
            Files.write(engine.getLocalFile(root, "jar", true), new byte[7]);
            Files.write(engine.forVersion("3.8.0").getLocalFile(root, "jar", true), new byte[3]);
            assertEquals(new StorageCleanupService.Inventory(1, 3, 10), service.inspect().join());
        }
    }

    @Test
    void whenRestartPendingThenRejectInventory() {
        when(plugins.getRegistryProxy().isRestartRequired()).thenReturn(true);
        assertThrows(CompletionException.class, () -> service.inspect().join());
    }

    @Test
    void whenInstallationPendingThenRejectInventory() {
        when(plugins.getPluginInstallService().isInstallationInProgress()).thenReturn(true);
        assertThrows(CompletionException.class, () -> service.inspect().join());
    }

    @Test
    void whenEngineUnknownThenRejectInventory() {
        when(modules.loadEngineModule()).thenReturn(null);
        assertThrows(CompletionException.class, () -> service.inspect().join());
    }

    @Test
    void whenCleanWithoutPermissionThenRejectRequest() {
        try (var session = mockStatic(UserSession.class)) {
            session.when(UserSession::getCurrent).thenReturn(mock(UserSession.class));
            assertThrows(CompletionException.class, () -> service.clean(null).join());
        }
    }

    @Test
    void whenCleanApprovedInventoryThenRemoveOnlyObsoleteArchive() throws Exception {
        try (var working = mockStatic(WorkingDir.class); var session = mockStatic(UserSession.class)) {
            working.when(WorkingDir::getLibPath).thenReturn(root);
            var actor = mock(UserSession.class);
            session.when(UserSession::getCurrent).thenReturn(actor);
            when(actor.hasPermission(SystemPermissions.SYSTEM_AUTO_UPDATE)).thenReturn(true);
            var current = Files.write(engine.getLocalFile(root, "jar", true), new byte[7]);
            var old = Files.write(engine.forVersion("3.8.0").getLocalFile(root, "jar", true), new byte[3]);
            var approved = service.inspect().join();
            assertEquals(3L, service.clean(approved).join());
            assertTrue(Files.exists(current));
            assertTrue(Files.notExists(old));
        }
    }

    @Test
    void whenInventoryChangesThenRejectCleanup() throws Exception {
        try (var working = mockStatic(WorkingDir.class); var session = mockStatic(UserSession.class)) {
            working.when(WorkingDir::getLibPath).thenReturn(root);
            var actor = mock(UserSession.class);
            session.when(UserSession::getCurrent).thenReturn(actor);
            when(actor.hasPermission(SystemPermissions.SYSTEM_AUTO_UPDATE)).thenReturn(true);
            var approved = service.inspect().join();
            var old = Files.write(engine.forVersion("3.8.0").getLocalFile(root, "jar", true), new byte[3]);
            assertThrows(CompletionException.class, () -> service.clean(approved).join());
            assertTrue(Files.exists(old));
        }
    }
}
