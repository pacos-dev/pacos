package org.pacos.core.component.plugin.service;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.pacos.config.property.WorkingDir;
import org.pacos.config.repository.PomDependencyResolver;
import org.pacos.config.repository.data.AppRepository;
import org.pacos.config.repository.info.Plugin;
import org.pacos.core.component.plugin.domain.AppPlugin;
import org.pacos.core.component.plugin.dto.PluginDTO;
import org.pacos.core.component.plugin.manager.PluginManager;
import org.pacos.core.component.plugin.manager.PluginManager.ArtifactOperations;
import org.pacos.core.component.plugin.manager.PluginState;
import org.pacos.core.component.plugin.manager.data.PluginJar;
import org.pacos.core.component.plugin.manager.type.PluginStatusEnum;
import org.pacos.core.component.plugin.repository.PacosPluginRepository;
import org.springframework.context.ApplicationEventPublisher;

import static java.util.List.of;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PluginInstallLifecycleTest {

    private PacosPluginRepository repository;
    private PluginService pluginService;
    private PluginState pluginState;
    private PluginManager pluginManager;
    private ArtifactOperations operations;
    private PluginFileStorageService fileStorageService;
    private ApplicationEventPublisher eventPublisher;
    private PluginInstallService installService;
    private PluginInstallService installServiceProxy;

    @org.junit.jupiter.api.io.TempDir
    private Path tempDir;

    @BeforeEach
    void setUp() {
        repository = mock(PacosPluginRepository.class);
        pluginService = mock(PluginService.class);
        pluginState = new PluginState();
        pluginManager = mock(PluginManager.class);
        operations = mock(ArtifactOperations.class);
        when(pluginManager.executeArtifactOperation(any(PluginDTO.class), any())).thenAnswer(invocation -> {
            Consumer<ArtifactOperations> action = invocation.getArgument(1);
            action.accept(operations);
            return CompletableFuture.completedFuture(null);
        });
        fileStorageService = mock(PluginFileStorageService.class);
        eventPublisher = mock(ApplicationEventPublisher.class);
        installServiceProxy = mock(PluginInstallService.class);
        PluginUpdateService updateService = new PluginUpdateService(
                installServiceProxy, pluginManager, pluginService, pluginState);
        installService = new PluginInstallService(
                repository, pluginService, pluginState, fileStorageService, eventPublisher, installServiceProxy,
                updateService);
        doAnswer(invocation -> {
            installService.savePlugin(invocation.getArgument(0));
            return null;
        }).when(installServiceProxy).savePlugin(any(PluginDTO.class));
        doAnswer(invocation -> {
            installService.savePluginForUpdate(invocation.getArgument(0));
            return null;
        }).when(installServiceProxy).savePluginForUpdate(any(PluginDTO.class));
        when(repository.findByArtifactNameAndGroupId(any(), any())).thenReturn(of());
    }

    @Test
    void initMarksPersistedPluginsAsFinishedAndSkipsTheirDownload() {
        PluginDTO installed = plugin();
        when(pluginService.findNotRemovedPlugin()).thenReturn(of(installed));
        pluginState.addPlugin(installed);

        installService.init();

        try (MockedStatic<PluginDownloadService> download = mockStatic(PluginDownloadService.class)) {
            installService.downloadAndInstallPluginFromRemote(installed, AppRepository.pluginRepo());
            download.verifyNoInteractions();
        }
        assertFalse(installService.isInstallationInProgress());
    }

    @Test
    void whenInstallSnapshotThenUseResolvedArchive() throws Exception {
        var requested = plugin();
        requested.setVersion("3.2-SNAPSHOT");
        var resolved = requested.toArtifact().forVersion("3.2-20261217.123123-4");
        var repo = AppRepository.pluginRepo();
        Path libRoot = Files.createDirectory(tempDir.resolve("lib"));
        Path archive = libRoot.resolve(resolved.getJarPath());
        Files.createDirectories(archive.getParent());
        Files.writeString(archive, "timestamped build");
        try (var workingDir = mockStatic(WorkingDir.class);
             var resolver = mockStatic(PomDependencyResolver.class)) {
            workingDir.when(WorkingDir::getLibPath).thenReturn(libRoot);
            resolver.when(() -> PomDependencyResolver.resolveSnapshot(
                    requested.toArtifact(), repo, "jar")).thenReturn(resolved);
            installService.downloadAndInstallPluginFromRemote(requested, repo);

            var installed = pluginState.getPlugins().iterator().next();
            assertEquals(resolved, installed.toArtifact());
            var jar = new PluginJar(installed);
            assertEquals("timestamped build", Files.readString(jar.getLibPath()));
            verify(repository).save(org.mockito.ArgumentMatchers.argThat(
                    rec -> resolved.version().equals(rec.getVersion())));
            assertEquals("3.2-SNAPSHOT", requested.getVersion());
            assertFalse(Files.exists(libRoot.resolve(requested.toArtifact().getJarPath())));
        }
    }

    @Test
    void successfulDownloadPersistsPluginAndPublishesStartRequest() {
        PluginDTO requested = plugin();

        try (MockedStatic<PluginDownloadService> download = mockStatic(PluginDownloadService.class)) {
            download.when(() -> PluginDownloadService.downloadPlugin(
                    any(AppRepository.class), any(), any(PluginDTO.class))).thenReturn(requested);

            installService.downloadAndInstallPluginFromRemote(requested, AppRepository.pluginRepo());

            verify(repository).save(any(AppPlugin.class));
            verify(eventPublisher).publishEvent(new PluginStartRequestedEvent(requested));
            assertTrue(pluginState.getPlugins().contains(requested));
            assertFalse(installService.isInstallationInProgress());
        }
    }

    @Test
    void whenAppStoreUpdatesPluginThenKeepOnlyTheRunningNewVersion() {
        PluginDTO installed = plugin();
        PluginDTO requested = plugin();
        requested.setVersion("1.1");
        keepRunningPluginUntilUpdateStopsIt(installed);
        when(operations.start(requested)).thenAnswer(invocation -> {
            assertEquals(Set.of(requested), pluginState.getPlugins());
            pluginState.setState(requested, PluginStatusEnum.ON);
            return true;
        });

        try (MockedStatic<PluginDownloadService> download = mockStatic(PluginDownloadService.class)) {
            download.when(() -> PluginDownloadService.downloadPlugin(
                    any(AppRepository.class), any(), any(PluginDTO.class))).thenReturn(requested);

            installService.downloadAndInstallPluginFromRemote(requested, AppRepository.pluginRepo());
        }

        assertEquals(Set.of(requested), pluginState.getPlugins());
        assertEquals(PluginStatusEnum.ON, pluginState.getState(requested));
        verify(pluginService).removePluginVersion(installed);
        verify(eventPublisher, never()).publishEvent(new PluginStartRequestedEvent(requested));
    }

    @Test
    void whenAppStoreUpdateCannotStartThenRestoreThePreviousVersion() {
        PluginDTO installed = plugin();
        PluginDTO requested = plugin();
        requested.setVersion("1.1");
        keepRunningPluginUntilUpdateStopsIt(installed);
        when(operations.start(requested)).thenReturn(false);
        when(operations.start(installed)).thenAnswer(invocation -> {
            pluginState.setState(installed, PluginStatusEnum.ON);
            return true;
        });

        try (MockedStatic<PluginDownloadService> download = mockStatic(PluginDownloadService.class)) {
            download.when(() -> PluginDownloadService.downloadPlugin(
                    any(AppRepository.class), any(), any(PluginDTO.class))).thenReturn(requested);
            AppRepository appRepository = AppRepository.pluginRepo();

            assertThrows(IllegalStateException.class,
                    () -> installService.downloadAndInstallPluginFromRemote(requested, appRepository));
        }

        assertEquals(Set.of(installed), pluginState.getPlugins());
        assertEquals(PluginStatusEnum.ON, pluginState.getState(installed));
        assertFalse(installService.isInstallationInProgress());
        verify(pluginService).removePluginVersion(requested);
        verify(pluginService, never()).removePluginVersion(installed);
    }

    @Test
    void failedDownloadClearsInProgressStatusAndDoesNotPersistPlugin() {
        PluginDTO requested = plugin();

        try (MockedStatic<PluginDownloadService> download = mockStatic(PluginDownloadService.class)) {
            download.when(() -> PluginDownloadService.downloadPlugin(
                    any(AppRepository.class), any(), any(PluginDTO.class))).thenAnswer(invocation -> {
                requested.setErrMsg("repository unavailable");
                return requested;
            });

            installService.downloadAndInstallPluginFromRemote(requested, AppRepository.pluginRepo());

            verify(repository, org.mockito.Mockito.never()).save(any(AppPlugin.class));
            assertFalse(installService.isInstallationInProgress());
        }
    }

    @Test
    void duplicateInstallOfAlreadyInstalledPluginDoesNotDownloadAgain() {
        PluginDTO requested = plugin();

        try (MockedStatic<PluginDownloadService> download = mockStatic(PluginDownloadService.class)) {
            download.when(() -> PluginDownloadService.downloadPlugin(
                    any(AppRepository.class), any(), any(PluginDTO.class))).thenReturn(requested);
            installService.downloadAndInstallPluginFromRemote(requested, AppRepository.pluginRepo());
            installService.downloadAndInstallPluginFromRemote(requested, AppRepository.pluginRepo());

            download.verify(() -> PluginDownloadService.downloadPlugin(
                    any(AppRepository.class), any(), any(PluginDTO.class)));
        }
    }

    @Test
    void runtimeFailureDuringPersistenceClearsDownloadStatusAndPropagates() {
        PluginDTO requested = plugin();
        doThrow(new IllegalStateException("database unavailable"))
                .when(repository).save(any(AppPlugin.class));

        try (MockedStatic<PluginDownloadService> download = mockStatic(PluginDownloadService.class)) {
            download.when(() -> PluginDownloadService.downloadPlugin(
                    any(AppRepository.class), any(), any(PluginDTO.class))).thenReturn(requested);
            AppRepository appRepository = AppRepository.pluginRepo();
            assertThrows(IllegalStateException.class,
                    () -> installService.downloadAndInstallPluginFromRemote(requested, appRepository));

            assertFalse(installService.isInstallationInProgress());
        }
    }

    @Test
    void whenPersistenceFailsThenRemoveDownloadedPluginArtifact() throws Exception {
        PluginDTO requested = plugin();
        Path libRoot = Files.createDirectories(tempDir.resolve("lib"));
        Path artifactPath = libRoot.resolve(requested.toArtifact().getJarPath());
        Files.createDirectories(artifactPath.getParent());
        Files.write(artifactPath, new byte[] { 1, 2, 3 });
        doThrow(new IllegalStateException("database unavailable"))
                .when(repository).save(any(AppPlugin.class));

        try (MockedStatic<WorkingDir> workingDir = mockStatic(WorkingDir.class);
             MockedStatic<PluginDownloadService> download = mockStatic(PluginDownloadService.class)) {
            workingDir.when(WorkingDir::getLibPath).thenReturn(libRoot);
            download.when(() -> PluginDownloadService.downloadPlugin(
                    any(AppRepository.class), any(), any(PluginDTO.class))).thenReturn(requested);

            AppRepository appRepository = AppRepository.pluginRepo();
            assertThrows(IllegalStateException.class,
                    () -> installService.downloadAndInstallPluginFromRemote(requested, appRepository));
        }

        assertFalse(Files.exists(artifactPath));
    }

    @Test
    void whenCleanupDownloadedArtifactThenRemoveOnlyArtifactInsideLibraryRoot() throws Exception {
        PluginDTO requested = plugin();
        Path libRoot = Files.createDirectories(tempDir.resolve("lib"));
        Path artifactPath = libRoot.resolve(requested.toArtifact().getJarPath());
        Files.createDirectories(artifactPath.getParent());
        Files.write(artifactPath, new byte[] { 1, 2, 3 });

        try (MockedStatic<WorkingDir> workingDir = mockStatic(WorkingDir.class)) {
            workingDir.when(WorkingDir::getLibPath).thenReturn(libRoot);
            installService.cleanupDownloadedArtifact(requested, new IllegalStateException("persistence failed"));
        }

        assertFalse(Files.exists(artifactPath));
    }

    @Test
    void whenEventPublicationFailsThenKeepPersistedPluginArtifact() throws Exception {
        PluginDTO requested = plugin();
        Path libRoot = Files.createDirectories(tempDir.resolve("lib"));
        Path artifactPath = libRoot.resolve(requested.toArtifact().getJarPath());
        Files.createDirectories(artifactPath.getParent());
        Files.write(artifactPath, new byte[] { 1, 2, 3 });
        doThrow(new IllegalStateException("event publication failed"))
                .when(eventPublisher).publishEvent(any(Object.class));

        try (MockedStatic<WorkingDir> workingDir = mockStatic(WorkingDir.class);
             MockedStatic<PluginDownloadService> download = mockStatic(PluginDownloadService.class)) {
            workingDir.when(WorkingDir::getLibPath).thenReturn(libRoot);
            download.when(() -> PluginDownloadService.downloadPlugin(
                    any(AppRepository.class), any(), any(PluginDTO.class))).thenReturn(requested);
            AppRepository repo = AppRepository.pluginRepo();
            assertThrows(IllegalStateException.class,
                    () -> installService.downloadAndInstallPluginFromRemote(requested, repo));
        }

        assertTrue(Files.exists(artifactPath));
    }

    @Test
    void uploadedPluginFileIsDelegatedToStorageService() throws Exception {
        UploadedPluginInfo info = new UploadedPluginInfo(plugin(), new byte[] { 1, 2, 3 }, "plugin.jar");

        installService.storePluginFile(info);

        verify(fileStorageService).storePluginFile(info);
    }

    private void keepRunningPluginUntilUpdateStopsIt(PluginDTO installed) {
        pluginState.setState(installed, PluginStatusEnum.ON);
        when(pluginService.findByArtifactNameAndGroupId(installed.getArtifactName(), installed.getGroupId()))
                .thenReturn(of(installed));
        when(operations.stop(installed)).thenAnswer(invocation -> {
            pluginState.setState(installed, PluginStatusEnum.OFF);
            return true;
        });
        doAnswer(invocation -> pluginState.removePlugin(invocation.getArgument(0)))
                .when(operations).remove(any(PluginDTO.class));
        doAnswer(invocation -> {
            pluginState.addPlugin(invocation.getArgument(0));
            return null;
        }).when(pluginManager).addPlugin(installed);
    }

    private static PluginDTO plugin() {
        return new PluginDTO(new Plugin("com.example", "coverage-plugin", "", "1.0", "", ""));
    }
}
