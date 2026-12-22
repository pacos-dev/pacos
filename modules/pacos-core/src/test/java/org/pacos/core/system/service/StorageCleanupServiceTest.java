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
        var inspect = service.inspect();
        assertThrows(CompletionException.class, inspect::join);
    }

    @Test
    void whenInstallationPendingThenRejectInventory() {
        when(plugins.getPluginInstallService().isInstallationInProgress()).thenReturn(true);
        var inspect = service.inspect();
        assertThrows(CompletionException.class, inspect::join);
    }

    @Test
    void whenEngineUnknownThenRejectInventory() {
        when(modules.loadEngineModule()).thenReturn(null);
        var inspect = service.inspect();
        assertThrows(CompletionException.class, inspect::join);
    }

    @Test
    void whenCleanWithoutPermissionThenRejectRequest() {
        try (var session = mockStatic(UserSession.class)) {
            session.when(UserSession::getCurrent).thenReturn(mock(UserSession.class));
            var clean = service.clean(null);
            assertThrows(CompletionException.class, clean::join);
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
            var clean = service.clean(approved);
            assertThrows(CompletionException.class, clean::join);
            assertTrue(Files.exists(old));
        }
    }

    @Test
    void whenCallCleanUnknownThenRemoveUnrecognizedFilesOnly() throws Exception {
        try (var working = mockStatic(WorkingDir.class); var session = mockStatic(UserSession.class)) {
            working.when(WorkingDir::getLibPath).thenReturn(root);
            var actor = mock(UserSession.class);
            session.when(UserSession::getCurrent).thenReturn(actor);
            when(actor.isAdminSession()).thenReturn(true);
            when(actor.hasPermission(SystemPermissions.SYSTEM_AUTO_UPDATE)).thenReturn(true);
            var current = Files.write(engine.getLocalFile(root, "jar", true), new byte[7]);
            var unknown = Files.write(root.resolve("unknown.txt"), new byte[5]);
            var old = Files.write(engine.forVersion("3.8.0").getLocalFile(root, "jar", true), new byte[3]);
            assertEquals(List.of(new StorageCleanupService.LibraryFile("unknown.txt", 5)), service.files(false).join());
            assertEquals(1, service.files(true).join().size());
            var approved = service.inspect().join();
            assertEquals(5L, service.cleanUnknown(approved).join());
            assertTrue(Files.notExists(unknown));
            assertTrue(Files.exists(current));
            assertTrue(Files.exists(old));

            var unknownClean = service.cleanUnknown(approved);
            assertThrows(CompletionException.class, unknownClean::join);
        }
    }

    @Test
    void whenCallFilesAndCleanUnknownWithoutAdminThenRejectAccess() {
        try (var session = mockStatic(UserSession.class)) {
            var actor = mock(UserSession.class);
            session.when(UserSession::getCurrent).thenReturn(actor);
            var files = service.files(false);
            var unknown = service.cleanUnknown(null);
            assertThrows(CompletionException.class, files::join);
            assertThrows(CompletionException.class, unknown::join);
            when(actor.isAdminSession()).thenReturn(true);
            assertThrows(CompletionException.class, unknown::join);
        }
    }
}
