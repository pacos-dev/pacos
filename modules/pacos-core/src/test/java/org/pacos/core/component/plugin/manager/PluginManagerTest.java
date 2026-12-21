package org.pacos.core.component.plugin.manager;

import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.pacos.config.property.WorkingDir;
import org.pacos.core.component.plugin.domain.AppPlugin;
import org.pacos.core.component.plugin.dto.PluginDTO;
import org.pacos.core.component.plugin.manager.data.PluginJar;
import org.pacos.core.component.plugin.manager.type.PluginStatusEnum;
import org.pacos.core.component.plugin.repository.PacosPluginRepository;
import org.pacos.core.component.plugin.service.PluginFileStorageService;
import org.pacos.core.component.plugin.service.PluginService;
import org.pacos.core.component.plugin.service.UploadedPluginInfo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

class PluginManagerTest {

    @TempDir
    Path tempDir;

    private PluginService pluginService;
    private PluginState pluginState;
    private PluginLifecycle pluginLifecycle;
    private PluginManager manager;

    @BeforeEach
    void setUp() {
        pluginService = mock(PluginService.class);
        pluginState = spy(new PluginState());
        pluginLifecycle = mock(PluginLifecycle.class);
        manager = new PluginManager(pluginService, pluginState, pluginLifecycle);
    }

    @Test
    void whenCallInitializePluginsThenInitializeResourcesAndCatalogBeforeStartingEnabledPluginsSequentially() {
        PluginDTO disabledPlugin = createPlugin("1.0");
        PluginDTO firstEnabledPlugin = createPlugin("1.1");
        PluginDTO secondEnabledPlugin = createPlugin("1.2");
        when(pluginService.findNotRemovedPlugin())
                .thenReturn(List.of(disabledPlugin, firstEnabledPlugin, secondEnabledPlugin));
        when(pluginService.findEnabledPlugin()).thenReturn(List.of(firstEnabledPlugin, secondEnabledPlugin));
        CompletableFuture<Boolean> firstStart = spy(CompletableFuture.completedFuture(false));
        CompletableFuture<Boolean> secondStart = spy(CompletableFuture.completedFuture(true));
        when(pluginLifecycle.startPlugin(firstEnabledPlugin)).thenReturn(firstStart);
        when(pluginLifecycle.startPlugin(secondEnabledPlugin)).thenReturn(secondStart);

        manager.initializePluginsOnApplicationReadyEvent();

        InOrder order = inOrder(pluginLifecycle, pluginService, pluginState, firstStart, secondStart);
        order.verify(pluginLifecycle).initializeResources();
        order.verify(pluginService).findNotRemovedPlugin();
        order.verify(pluginState).addPlugin(disabledPlugin);
        order.verify(pluginState).addPlugin(firstEnabledPlugin);
        order.verify(pluginState).addPlugin(secondEnabledPlugin);
        order.verify(pluginService).findEnabledPlugin();
        order.verify(pluginLifecycle).startPlugin(firstEnabledPlugin);
        order.verify(firstStart).join();
        order.verify(pluginLifecycle).startPlugin(secondEnabledPlugin);
        order.verify(secondStart).join();
        verifyNoMoreInteractions(pluginLifecycle);
        assertEquals(PluginStatusEnum.OFF, pluginState.getState(disabledPlugin));
        assertEquals(Set.of(disabledPlugin, firstEnabledPlugin, secondEnabledPlugin), pluginState.getPlugins());
    }

    @Test
    void whenCallAddPluginThenAddPluginToCatalogWithOffState() {
        PluginDTO plugin = createPlugin("1.0");

        manager.addPlugin(plugin);

        verify(pluginState).addPlugin(plugin);
        assertEquals(PluginStatusEnum.OFF, pluginState.getState(plugin));
        assertEquals(Set.of(plugin), pluginState.getPlugins());
        verifyNoInteractions(pluginLifecycle);
    }

    @Test
    void whenCallAddPluginAgainThenPreserveStateAndSingleCatalogEntry() {
        PluginDTO plugin = createPlugin("1.0");
        manager.addPlugin(plugin);
        pluginState.setState(plugin, PluginStatusEnum.ON);
        PluginDTO equivalentPlugin = createPlugin("1.0");

        manager.addPlugin(equivalentPlugin);

        verify(pluginState).addPlugin(same(equivalentPlugin));
        assertEquals(PluginStatusEnum.ON, pluginState.getState(equivalentPlugin));
        assertEquals(Set.of(plugin), pluginState.getPlugins());
        verifyNoInteractions(pluginLifecycle);
    }

    @Test
    void whenCallStartPluginThenReturnUnchangedLifecycleFuture() {
        PluginDTO plugin = createPlugin("1.0");
        CompletableFuture<Boolean> future = new CompletableFuture<>();
        when(pluginLifecycle.startPlugin(plugin)).thenReturn(future);

        assertSame(future, manager.startPlugin(plugin));

        verify(pluginLifecycle).startPlugin(plugin);
        verifyNoInteractions(pluginState);
    }

    @Test
    void whenCallStopPluginThenReturnUnchangedLifecycleFuture() {
        PluginDTO plugin = createPlugin("1.0");
        CompletableFuture<Boolean> future = new CompletableFuture<>();
        when(pluginLifecycle.stopPlugin(plugin)).thenReturn(future);

        assertSame(future, manager.stopPlugin(plugin));

        verify(pluginLifecycle).stopPlugin(plugin);
        verifyNoInteractions(pluginState);
    }

    @Test
    void whenCallRemovePluginThenRemoveFromCatalogOnlyThroughLifecycleCallback() {
        PluginDTO plugin = createPlugin("1.0");
        manager.addPlugin(plugin);
        pluginState.setState(plugin, PluginStatusEnum.ON);

        manager.removePlugin(plugin);

        ArgumentCaptor<Runnable> callback = ArgumentCaptor.forClass(Runnable.class);
        verify(pluginLifecycle).removePlugin(eq(plugin), callback.capture());
        assertEquals(PluginStatusEnum.ON, pluginState.getState(plugin));
        assertEquals(Set.of(plugin), pluginState.getPlugins());

        callback.getValue().run();

        assertNull(pluginState.getState(plugin));
        assertTrue(pluginState.getPlugins().isEmpty());
    }

    @Test
    void whenCallRemovePluginAndCleanupFailsAfterCallbackThenPropagateFailureAndKeepCatalogEmpty() {
        PluginDTO plugin = createPlugin("1.0");
        manager.addPlugin(plugin);
        IllegalStateException failure = new IllegalStateException("cleanup failed");
        doAnswer(invocation -> {
            invocation.getArgument(1, Runnable.class).run();
            throw failure;
        }).when(pluginLifecycle).removePlugin(eq(plugin), any(Runnable.class));

        assertSame(failure, assertThrows(IllegalStateException.class, () -> manager.removePlugin(plugin)));

        assertNull(pluginState.getState(plugin));
        assertTrue(pluginState.getPlugins().isEmpty());
    }

    @Test
    void whenCallRemovePluginAndLifecycleFailsBeforeCallbackThenPropagateFailureWithoutRemovingCatalogEntry() {
        PluginDTO plugin = createPlugin("1.0");
        manager.addPlugin(plugin);
        IllegalStateException failure = new IllegalStateException("removal failed");
        doThrow(failure).when(pluginLifecycle).removePlugin(eq(plugin), any(Runnable.class));

        assertSame(failure, assertThrows(IllegalStateException.class, () -> manager.removePlugin(plugin)));

        assertEquals(PluginStatusEnum.OFF, pluginState.getState(plugin));
        assertEquals(Set.of(plugin), pluginState.getPlugins());
    }

    @Test
    void whenUninstallPluginFailsToStopThenPreserveArchive() throws Exception {
        PluginDTO plugin = createPlugin("1.0");
        var repository = mock(PacosPluginRepository.class);
        var uninstallManager = prepareUninstall(plugin, repository, false);
        try (var workingDir = mockStatic(WorkingDir.class)) {
            workingDir.when(WorkingDir::getLibPath).thenReturn(tempDir);
            Path archive = writeArchive(plugin);
            assertThrows(IllegalStateException.class, () -> uninstallManager.uninstallPlugin(plugin));
            assertEquals("original archive", Files.readString(archive));
            assertEquals(Set.of(plugin), pluginState.getPlugins());
            verifyNoInteractions(repository);
        }
    }

    @Test
    void whenArchiveDeletionFailsThenRejectUninstallation() throws Exception {
        PluginDTO plugin = createPlugin("1.0");
        var repository = mock(PacosPluginRepository.class);
        var uninstallManager = prepareUninstall(plugin, repository, true);
        Path archive = tempDir.resolve(plugin.toArtifact().getJarPath());
        Files.createDirectories(archive);
        Path data = Files.writeString(archive.resolve("keep"), "data");
        try (var workingDir = mockStatic(WorkingDir.class)) {
            workingDir.when(WorkingDir::getLibPath).thenReturn(tempDir);
            assertThrows(UncheckedIOException.class, () -> uninstallManager.uninstallPlugin(plugin));
        }
        assertEquals("data", Files.readString(data));
        assertEquals(Set.of(plugin), pluginState.getPlugins());
        verify(repository, never()).deleteAll(any());
    }

    @Test
    void whenUninstallPluginThenAllowReinstallWithDifferentArchiveContent() throws Exception {
        PluginDTO plugin = createPlugin("1.0");
        var repository = mock(PacosPluginRepository.class);
        var uninstallManager = prepareUninstall(plugin, repository, true);
        try (var workingDir = mockStatic(WorkingDir.class)) {
            workingDir.when(WorkingDir::getLibPath).thenReturn(tempDir);
            Path archive = writeArchive(plugin);
            uninstallManager.uninstallPlugin(plugin).join();
            assertFalse(Files.exists(archive));
            when(repository.findByArtifactNameAndGroupId(plugin.getArtifactName(), plugin.getGroupId()))
                    .thenReturn(List.of());
            new PluginFileStorageService(repository).storePluginFile(
                    new UploadedPluginInfo(plugin, "new archive".getBytes(java.nio.charset.StandardCharsets.UTF_8),
                            archive.getFileName().toString()));
            assertEquals("new archive", Files.readString(archive));
        }
    }

    @Test
    void whenUninstallPluginThenPreservePersistentData() throws Exception {
        PluginDTO plugin = createPlugin("1.0");
        var repository = mock(PacosPluginRepository.class);
        var uninstallManager = prepareUninstall(plugin, repository, true);
        Path module = Files.createDirectories(tempDir.resolve("module/test"));
        for (String file : List.of("database.db", "plugin.properties", "plugin.log", "documents.txt")) {
            Files.writeString(module.resolve(file), file);
        }
        Path lib = Files.createDirectory(tempDir.resolve("lib"));
        try (var workingDir = mockStatic(WorkingDir.class)) {
            workingDir.when(WorkingDir::getLibPath).thenReturn(lib);
            var jar = new PluginJar(plugin);
            Files.createDirectories(jar.getLibPath().getParent());
            Files.writeString(jar.getLibPath(), "archive");
            uninstallManager.uninstallPlugin(plugin).join();
            assertFalse(jar.exists());
        }
        for (String file : List.of("database.db", "plugin.properties", "plugin.log", "documents.txt")) {
            assertEquals(file, Files.readString(module.resolve(file)));
        }
    }

    @Test
    void whenUninstallTimestampedSnapshotThenDeleteInstalledArchive() throws Exception {
        PluginDTO plugin = createPlugin("3.2-20261217.123123-4");
        var repository = mock(PacosPluginRepository.class);
        var uninstallManager = prepareUninstall(plugin, repository, true);
        var rec = new AppPlugin(plugin.getGroupId(), plugin.getArtifactName(), plugin.getVersion());
        when(repository.findByArtifactNameAndGroupId(plugin.getArtifactName(), plugin.getGroupId()))
                .thenReturn(List.of(rec));
        try (var workingDir = mockStatic(WorkingDir.class)) {
            workingDir.when(WorkingDir::getLibPath).thenReturn(tempDir);
            Path archive = writeArchive(plugin);
            Path other = writeArchive(createPlugin("3.2-20261217.123123-5"));
            uninstallManager.uninstallPlugin(plugin).join();
            assertFalse(Files.exists(archive));
            assertEquals("original archive", Files.readString(other));
        }
        verify(repository).deleteAll(List.of(rec));
        assertNull(pluginState.getState(plugin));
    }

    private PluginManager prepareUninstall(PluginDTO plugin, PacosPluginRepository repository, boolean stopped) {
        pluginState.addPlugin(plugin);
        when(pluginLifecycle.stopInOperation(plugin)).thenReturn(stopped);
        when(pluginLifecycle.executeArtifactOperation(eq(plugin), any(Runnable.class))).thenAnswer(invocation -> {
            invocation.getArgument(1, Runnable.class).run();
            return CompletableFuture.completedFuture(null);
        });
        doAnswer(invocation -> {
            invocation.getArgument(1, Runnable.class).run();
            return null;
        }).when(pluginLifecycle).removePlugin(eq(plugin), any(Runnable.class));
        return new PluginManager(new PluginService(repository, pluginState), pluginState, pluginLifecycle);
    }

    private Path writeArchive(PluginDTO plugin) throws Exception {
        Path archive = new PluginJar(plugin).getLibPath();
        Files.createDirectories(archive.getParent());
        return Files.writeString(archive, "original archive");
    }

    @Test
    void whenUninstallSucceedsThenDeletePersistentEntryBeforeRemovingMemoryCatalog() {
        PluginDTO plugin = createPlugin("1.0");
        manager.addPlugin(plugin);
        when(pluginLifecycle.stopInOperation(plugin)).thenReturn(true);
        when(pluginLifecycle.executeArtifactOperation(eq(plugin), any(Runnable.class))).thenAnswer(invocation -> {
            invocation.getArgument(1, Runnable.class).run();
            return CompletableFuture.completedFuture(null);
        });
        doAnswer(invocation -> {
            invocation.getArgument(1, Runnable.class).run();
            return null;
        }).when(pluginLifecycle).removePlugin(eq(plugin), any(Runnable.class));

        manager.uninstallPlugin(plugin).join();

        var order = inOrder(pluginLifecycle, pluginService, pluginState);
        order.verify(pluginLifecycle).stopInOperation(plugin);
        order.verify(pluginLifecycle).removePlugin(eq(plugin), any(Runnable.class));
        order.verify(pluginService).removePluginVersion(plugin);
        order.verify(pluginState).removePlugin(plugin);
        assertNull(pluginState.getState(plugin));
    }

    @Test
    void whenScopedOperationEscapesCallbackThenRejectFurtherRuntimeAccess() {
        PluginDTO plugin = createPlugin("1.0");
        var retained = new AtomicReference<PluginManager.ArtifactOperations>();
        when(pluginLifecycle.executeArtifactOperation(eq(plugin), any(Runnable.class))).thenAnswer(invocation -> {
            invocation.getArgument(1, Runnable.class).run();
            return CompletableFuture.completedFuture(null);
        });

        manager.executeArtifactOperation(plugin, retained::set).join();

        var scoped = retained.get();
        assertThrows(IllegalStateException.class, () -> scoped.start(plugin));
        verify(pluginLifecycle, never()).startInOperation(plugin);
    }

    private PluginDTO createPlugin(String version) {
        PluginDTO plugin = new PluginDTO();
        plugin.setArtifactName("test");
        plugin.setGroupId("org.pacos");
        plugin.setVersion(version);
        return plugin;
    }
}
