package org.pacos.core.component.plugin.service;

import java.io.IOException;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.function.Consumer;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.pacos.config.repository.data.AppRepository;
import org.pacos.config.repository.info.Plugin;
import org.pacos.core.component.plugin.dto.PluginDTO;
import org.pacos.core.component.plugin.manager.PluginManager;
import org.pacos.core.component.plugin.manager.PluginManager.ArtifactOperations;
import org.pacos.core.component.plugin.manager.PluginState;
import org.pacos.core.component.plugin.manager.type.PluginStatusEnum;
import org.pacos.core.component.plugin.service.data.PluginUpdateResult;
import org.pacos.core.component.plugin.service.data.PluginsToUpdate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PluginUpdateServiceTest {

    private PluginUpdateService updatePluginService;
    private PluginInstallService pluginInstallService;
    private PluginService pluginService;
    private PluginManager pluginManager;
    private ArtifactOperations operations;
    private PluginState pluginState;

    @BeforeEach
    void setUp() {
        pluginInstallService = mock(PluginInstallService.class);
        pluginService = mock(PluginService.class);
        pluginManager = mock(PluginManager.class);
        operations = mock(ArtifactOperations.class);
        when(pluginManager.executeArtifactOperation(any(PluginDTO.class), any())).thenAnswer(invocation -> {
            Consumer<ArtifactOperations> action = invocation.getArgument(1);
            action.accept(operations);
            return CompletableFuture.completedFuture(null);
        });
        pluginState = new PluginState();
        org.mockito.Mockito.doAnswer(invocation -> {
            pluginState.addPlugin(invocation.getArgument(0));
            return null;
        }).when(pluginManager).addPlugin(org.mockito.ArgumentMatchers.any(PluginDTO.class));
        updatePluginService = new PluginUpdateService(pluginInstallService, pluginManager, pluginService, pluginState);
    }

    @Test
    void whenConcurrentSnapshotUpdateAlreadyInstalledCandidateThenSkipReplacement() {
        PluginDTO snapshot = createPlugin();
        snapshot.setVersion("2.0-20260101.120000-1");
        pluginState.addPlugin(snapshot);

        updatePluginService.replacePlugin(snapshot, List.of());

        verify(pluginInstallService, never()).savePluginForUpdate(snapshot);
        verify(operations, never()).start(snapshot);
    }

    @Test
    void whenSnapshotCandidateIsOlderThanInstalledVersionThenKeepCurrentVersion() {
        PluginDTO candidate = createPlugin();
        candidate.setVersion("2.0-20260101.120000-1");
        PluginDTO installed = candidate.forInstalledVersion("2.0-20260101.120000-2");
        pluginState.addPlugin(installed);
        var previousVersions = List.of(installed);

        var failure = assertThrows(IllegalStateException.class,
                () -> updatePluginService.replacePlugin(candidate, previousVersions));

        assertTrue(failure.getMessage().contains("Snapshot replacement is not newer"));
        verify(operations, never()).stop(installed);
        verify(pluginInstallService, never()).savePluginForUpdate(candidate);
    }

    @Test
    void whenNoPluginsToUpdateThenReturnEmptyList() {
        PluginUpdateResult result =
                updatePluginService.updatePlugins(new PluginsToUpdate(List.of(), java.util.Map.of(AppRepository.pluginRepo().url(), AppRepository.pluginRepo())));

        assertTrue(result.updated().isEmpty());
        assertTrue(result.failed().isEmpty());
    }

    @Test
    void whenPluginUpdateCompletesThenReturnPluginAsUpdated() {
        PluginDTO plugin = createPlugin();
        plugin.setRepoUrl(AppRepository.pluginRepo().url());
        PluginsToUpdate request = new PluginsToUpdate(List.of(plugin), java.util.Map.of(AppRepository.pluginRepo().url(), AppRepository.pluginRepo()));
        when(pluginService.findByArtifactNameAndGroupId(plugin.getArtifactName(), plugin.getGroupId()))
                .thenReturn(List.of());
        when(operations.start(plugin)).thenReturn(true);

        try (MockedStatic<PluginDownloadService> download = mockStatic(PluginDownloadService.class)) {
            download.when(() -> PluginDownloadService.downloadPlugin(request.repositoryFor(plugin), plugin.toArtifact(), plugin))
                    .thenReturn(plugin);

            PluginUpdateResult result = updatePluginService.updatePlugins(request);

            assertEquals(List.of(plugin), result.updated());
            assertTrue(result.failed().isEmpty());
            verify(pluginInstallService).savePluginForUpdate(plugin);
            verify(operations).start(plugin);
        }
    }

    @Test
    void whenUpdatedPluginStartsThenRemoveOldVersionAfterwards() {
        PluginDTO plugin = createPlugin();
        PluginDTO oldPlugin = createPlugin();
        oldPlugin.setVersion("0.9");
        plugin.setRepoUrl(AppRepository.pluginRepo().url());
        PluginsToUpdate request = new PluginsToUpdate(List.of(plugin), java.util.Map.of(AppRepository.pluginRepo().url(), AppRepository.pluginRepo()));
        pluginState.addPlugin(oldPlugin);
        pluginState.setState(oldPlugin, PluginStatusEnum.ON);
        when(pluginService.findByArtifactNameAndGroupId(plugin.getArtifactName(), plugin.getGroupId()))
                .thenReturn(List.of(oldPlugin));
        org.mockito.Mockito.doAnswer(invocation -> {
            pluginState.setState(oldPlugin, PluginStatusEnum.OFF);
            return true;
        }).when(operations).stop(oldPlugin);
        org.mockito.Mockito.doAnswer(invocation -> {
            pluginState.removePlugin(oldPlugin);
            return null;
        }).when(operations).remove(oldPlugin);
        when(operations.start(plugin)).thenAnswer(invocation -> {
            pluginState.setState(plugin, PluginStatusEnum.ON);
            return true;
        });

        try (MockedStatic<PluginDownloadService> download = mockStatic(PluginDownloadService.class)) {
            download.when(() -> PluginDownloadService.downloadPlugin(request.repositoryFor(plugin), plugin.toArtifact(), plugin))
                    .thenReturn(plugin);

            PluginUpdateResult result = updatePluginService.updatePlugins(request);

            assertEquals(List.of(plugin), result.updated());
            assertTrue(result.failed().isEmpty());
            org.mockito.InOrder order = org.mockito.Mockito.inOrder(operations, pluginService);
            order.verify(operations).start(plugin);
            order.verify(pluginService).removePluginVersion(oldPlugin);
        }
    }

    @Test
    void whenStoppingOldPluginFailsThenDoNotInstallNewPlugin() {
        PluginDTO plugin = createPlugin();
        PluginDTO oldPlugin = createPlugin();
        oldPlugin.setVersion("0.9");
        plugin.setRepoUrl(AppRepository.pluginRepo().url());
        PluginsToUpdate request = new PluginsToUpdate(List.of(plugin), java.util.Map.of(AppRepository.pluginRepo().url(), AppRepository.pluginRepo()));
        pluginState.addPlugin(oldPlugin);
        pluginState.setState(oldPlugin, PluginStatusEnum.ON);
        when(pluginService.findByArtifactNameAndGroupId(plugin.getArtifactName(), plugin.getGroupId()))
                .thenReturn(List.of(oldPlugin));
        when(operations.stop(oldPlugin)).thenReturn(false);
        when(operations.start(oldPlugin)).thenReturn(true);

        try (MockedStatic<PluginDownloadService> download = mockStatic(PluginDownloadService.class)) {
            download.when(() -> PluginDownloadService.downloadPlugin(request.repositoryFor(plugin), plugin.toArtifact(), plugin))
                    .thenReturn(plugin);

            PluginUpdateResult result = updatePluginService.updatePlugins(request);

            assertTrue(result.updated().isEmpty());
            assertEquals(List.of(plugin), result.failed());
            verify(pluginInstallService, never()).savePluginForUpdate(plugin);
            verify(operations, never()).start(plugin);
            verify(operations).start(oldPlugin);
            verify(pluginService, never()).removePlugin(oldPlugin);
        }
    }

    @Test
    void whenPersistingUpdatedPluginFailsThenCleanupDownloadedArtifactAndRestoreOldPlugin() {
        PluginDTO plugin = createPlugin();
        PluginDTO oldPlugin = createPlugin();
        oldPlugin.setVersion("0.9");
        plugin.setRepoUrl(AppRepository.pluginRepo().url());
        PluginsToUpdate request = new PluginsToUpdate(List.of(plugin), java.util.Map.of(AppRepository.pluginRepo().url(), AppRepository.pluginRepo()));
        pluginState.addPlugin(oldPlugin);
        pluginState.setState(oldPlugin, PluginStatusEnum.ON);
        when(pluginService.findByArtifactNameAndGroupId(plugin.getArtifactName(), plugin.getGroupId()))
                .thenReturn(List.of(oldPlugin));
        when(operations.stop(oldPlugin)).thenAnswer(invocation -> {
            pluginState.setState(oldPlugin, PluginStatusEnum.OFF);
            return true;
        });
        org.mockito.Mockito.doAnswer(invocation -> {
            pluginState.removePlugin(oldPlugin);
            return null;
        }).when(operations).remove(oldPlugin);
        org.mockito.Mockito.doThrow(new IllegalStateException("database unavailable"))
                .when(pluginInstallService).savePluginForUpdate(plugin);
        when(operations.start(oldPlugin)).thenReturn(true);

        try (MockedStatic<PluginDownloadService> download = mockStatic(PluginDownloadService.class)) {
            download.when(() -> PluginDownloadService.downloadPlugin(request.repositoryFor(plugin), plugin.toArtifact(), plugin))
                    .thenReturn(plugin);

            PluginUpdateResult result = updatePluginService.updatePlugins(request);

            assertTrue(result.updated().isEmpty());
            assertEquals(List.of(plugin), result.failed());
            verify(pluginInstallService).cleanupDownloadedArtifact(
                    org.mockito.ArgumentMatchers.eq(plugin),
                    org.mockito.ArgumentMatchers.any(RuntimeException.class));
            verify(operations).start(oldPlugin);
        }
    }

    @Test
    void whenStartingUpdatedPluginFailsThenPreserveAndRestoreOldPlugin() {
        PluginDTO plugin = createPlugin();
        PluginDTO oldPlugin = createPlugin();
        oldPlugin.setVersion("0.9");
        plugin.setRepoUrl(AppRepository.pluginRepo().url());
        PluginsToUpdate request = new PluginsToUpdate(List.of(plugin), java.util.Map.of(AppRepository.pluginRepo().url(), AppRepository.pluginRepo()));
        when(pluginService.findByArtifactNameAndGroupId(plugin.getArtifactName(), plugin.getGroupId()))
                .thenReturn(List.of(oldPlugin));
        pluginState.addPlugin(oldPlugin);
        pluginState.setState(oldPlugin, PluginStatusEnum.ON);
        when(operations.stop(oldPlugin)).thenAnswer(invocation -> {
            pluginState.setState(oldPlugin, PluginStatusEnum.OFF);
            return true;
        });
        org.mockito.Mockito.doAnswer(invocation -> {
            pluginState.removePlugin(oldPlugin);
            return null;
        }).when(operations).remove(oldPlugin);
        when(operations.start(plugin)).thenReturn(false);
        when(operations.start(oldPlugin)).thenReturn(true);

        try (MockedStatic<PluginDownloadService> download = mockStatic(PluginDownloadService.class)) {
            download.when(() -> PluginDownloadService.downloadPlugin(request.repositoryFor(plugin), plugin.toArtifact(), plugin))
                    .thenReturn(plugin);

            PluginUpdateResult result = updatePluginService.updatePlugins(request);

            assertTrue(result.updated().isEmpty());
            assertEquals(List.of(plugin), result.failed());
            verify(pluginInstallService).savePluginForUpdate(plugin);
            verify(pluginService).removePluginVersion(plugin);
            verify(pluginService, never()).removePluginVersion(oldPlugin);
            verify(operations).start(oldPlugin);
        }
    }

    @Test
    void whenUpdatedPluginStartFailsThenRestorePreviousErrorState() {
        PluginDTO plugin = createPlugin();
        PluginDTO oldPlugin = createPlugin();
        oldPlugin.setVersion("0.9");
        plugin.setRepoUrl(AppRepository.pluginRepo().url());
        PluginsToUpdate request = new PluginsToUpdate(List.of(plugin), java.util.Map.of(AppRepository.pluginRepo().url(), AppRepository.pluginRepo()));
        when(pluginService.findByArtifactNameAndGroupId(plugin.getArtifactName(), plugin.getGroupId()))
                .thenReturn(List.of(oldPlugin));
        pluginState.addPlugin(oldPlugin);
        pluginState.setState(oldPlugin, PluginStatusEnum.ERROR);
        when(operations.stop(oldPlugin)).thenReturn(true);
        org.mockito.Mockito.doAnswer(invocation -> {
            pluginState.removePlugin(oldPlugin);
            return null;
        }).when(operations).remove(oldPlugin);
        when(operations.start(plugin)).thenReturn(false);

        try (MockedStatic<PluginDownloadService> download = mockStatic(PluginDownloadService.class)) {
            download.when(() -> PluginDownloadService.downloadPlugin(request.repositoryFor(plugin), plugin.toArtifact(), plugin))
                    .thenReturn(plugin);

            PluginUpdateResult result = updatePluginService.updatePlugins(request);

            assertTrue(result.updated().isEmpty());
            assertEquals(List.of(plugin), result.failed());
            org.junit.jupiter.api.Assertions.assertEquals(PluginStatusEnum.ERROR, pluginState.getState(oldPlugin));
            verify(operations, never()).start(oldPlugin);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = { "1.0", "2.0-20260101.120000-1" })
    void whenSameVersionIsAlreadyInstalledThenDoNotDownloadAgain(String version) {
        PluginDTO plugin = createPlugin();
        plugin.setVersion(version);
        plugin.setRepoUrl(AppRepository.pluginRepo().url());
        PluginsToUpdate request = new PluginsToUpdate(List.of(plugin), java.util.Map.of(AppRepository.pluginRepo().url(), AppRepository.pluginRepo()));
        when(pluginService.findByArtifactNameAndGroupId(plugin.getArtifactName(), plugin.getGroupId()))
                .thenReturn(List.of(plugin));

        try (MockedStatic<PluginDownloadService> download = mockStatic(PluginDownloadService.class)) {
            PluginUpdateResult result = updatePluginService.updatePlugins(request);

            assertTrue(result.updated().isEmpty());
            assertEquals(List.of(plugin), result.failed());
            verify(pluginInstallService, never()).savePluginForUpdate(plugin);
            download.verifyNoInteractions();
        }
    }

    @Test
    void whenDownloadFailsThenReportFailureWithoutInstalling() {
        PluginDTO plugin = createPlugin();
        plugin.setRepoUrl(AppRepository.pluginRepo().url());
        PluginsToUpdate request = new PluginsToUpdate(List.of(plugin), java.util.Map.of(AppRepository.pluginRepo().url(), AppRepository.pluginRepo()));
        plugin.setErrMsg("Download failed");

        try (MockedStatic<PluginDownloadService> download = mockStatic(PluginDownloadService.class)) {
            download.when(() -> PluginDownloadService.downloadPlugin(request.repositoryFor(plugin), plugin.toArtifact(), plugin))
                    .thenReturn(plugin);

            PluginUpdateResult result = updatePluginService.updatePlugins(request);

            assertTrue(result.updated().isEmpty());
            assertEquals(List.of(plugin), result.failed());
            verify(pluginInstallService, never()).savePluginForUpdate(plugin);
        }
    }

    @Test
    void whenDownloadReturnsNullThenReportFailureWithoutInstalling() {
        PluginDTO plugin = createPlugin();
        plugin.setRepoUrl(AppRepository.pluginRepo().url());
        PluginsToUpdate request = new PluginsToUpdate(List.of(plugin), java.util.Map.of(AppRepository.pluginRepo().url(), AppRepository.pluginRepo()));
        when(pluginService.findByArtifactNameAndGroupId(plugin.getArtifactName(), plugin.getGroupId()))
                .thenReturn(List.of());

        try (MockedStatic<PluginDownloadService> download = mockStatic(PluginDownloadService.class)) {
            download.when(() -> PluginDownloadService.downloadPlugin(request.repositoryFor(plugin), plugin.toArtifact(), plugin))
                    .thenReturn(null);

            PluginUpdateResult result = updatePluginService.updatePlugins(request);

            assertTrue(result.updated().isEmpty());
            assertEquals(List.of(plugin), result.failed());
            assertNotNull(plugin.getErrMsg());
            verify(pluginInstallService, never()).savePluginForUpdate(plugin);
        }
    }

    @Test
    void whenDownloadThrowsThenContinueAndReportFailure() {
        PluginDTO plugin = createPlugin();
        plugin.setRepoUrl(AppRepository.pluginRepo().url());
        PluginsToUpdate request = new PluginsToUpdate(List.of(plugin), java.util.Map.of(AppRepository.pluginRepo().url(), AppRepository.pluginRepo()));
        when(pluginService.findByArtifactNameAndGroupId(plugin.getArtifactName(), plugin.getGroupId()))
                .thenReturn(List.of());

        try (MockedStatic<PluginDownloadService> download = mockStatic(PluginDownloadService.class)) {
            download.when(() -> PluginDownloadService.downloadPlugin(request.repositoryFor(plugin), plugin.toArtifact(), plugin))
                    .thenThrow(new IllegalStateException("repository unavailable"));

            PluginUpdateResult result = updatePluginService.updatePlugins(request);

            assertTrue(result.updated().isEmpty());
            assertEquals(List.of(plugin), result.failed());
            verify(pluginInstallService, never()).savePluginForUpdate(plugin);
        }
    }

    @Test
    void whenOldVersionCleanupFailsThenSuccessfulUpdateIsStillReported() {
        PluginDTO plugin = createPlugin();
        PluginDTO oldPlugin = createPlugin();
        oldPlugin.setVersion("0.9");
        plugin.setRepoUrl(AppRepository.pluginRepo().url());
        PluginsToUpdate request = new PluginsToUpdate(List.of(plugin), java.util.Map.of(AppRepository.pluginRepo().url(), AppRepository.pluginRepo()));
        when(pluginService.findByArtifactNameAndGroupId(plugin.getArtifactName(), plugin.getGroupId()))
                .thenReturn(List.of(oldPlugin));
        pluginState.addPlugin(oldPlugin);
        pluginState.setState(oldPlugin, PluginStatusEnum.ON);
        when(operations.stop(oldPlugin)).thenAnswer(invocation -> {
            pluginState.setState(oldPlugin, PluginStatusEnum.OFF);
            return true;
        });
        org.mockito.Mockito.doAnswer(invocation -> {
            pluginState.removePlugin(oldPlugin);
            return null;
        }).when(operations).remove(oldPlugin);
        when(operations.start(plugin)).thenReturn(true);
        org.mockito.Mockito.doThrow(new IllegalStateException("old jar cannot be deleted"))
                .when(pluginService).removePluginVersion(oldPlugin);

        try (MockedStatic<PluginDownloadService> download = mockStatic(PluginDownloadService.class)) {
            download.when(() -> PluginDownloadService.downloadPlugin(request.repositoryFor(plugin), plugin.toArtifact(), plugin))
                    .thenReturn(plugin);

            PluginUpdateResult result = updatePluginService.updatePlugins(request);

            assertEquals(List.of(plugin), result.updated());
            assertTrue(result.failed().isEmpty());
            verify(pluginService).removePluginVersion(oldPlugin);
        }
    }

    @Test
    void whenFailedUpdateCleanupThrowsThenDoNotDeleteReplacementArchive() {
        PluginDTO plugin = createPlugin();
        plugin.setRepoUrl(AppRepository.pluginRepo().url());
        PluginsToUpdate request = new PluginsToUpdate(List.of(plugin), java.util.Map.of(AppRepository.pluginRepo().url(), AppRepository.pluginRepo()));
        when(pluginService.findByArtifactNameAndGroupId(plugin.getArtifactName(), plugin.getGroupId()))
                .thenReturn(List.of());
        when(operations.start(plugin)).thenReturn(false);
        doThrow(new IllegalStateException("runtime cleanup failed"))
                .when(operations).remove(plugin);

        try (MockedStatic<PluginDownloadService> download = mockStatic(PluginDownloadService.class)) {
            download.when(() -> PluginDownloadService.downloadPlugin(request.repositoryFor(plugin), plugin.toArtifact(), plugin))
                    .thenReturn(plugin);

            PluginUpdateResult result = updatePluginService.updatePlugins(request);

            assertTrue(result.updated().isEmpty());
            assertEquals(List.of(plugin), result.failed());
            verify(operations).remove(plugin);
            verify(pluginService, never()).removePluginVersion(plugin);
        }
    }

    @Test
    void whenOldVersionPreparationFailsThenPreserveStateAndDoNotRestartOrReplace() {
        PluginDTO oldPlugin = createPlugin();
        oldPlugin.setVersion("0.9");
        PluginDTO replacement = createPlugin();
        pluginState.addPlugin(oldPlugin);
        pluginState.setState(oldPlugin, PluginStatusEnum.ON);
        when(operations.stop(oldPlugin)).thenAnswer(invocation -> {
            pluginState.setState(oldPlugin, PluginStatusEnum.STOP_FAILED);
            return false;
        });

        var previous = List.of(oldPlugin);
        assertThrows(IllegalStateException.class,
                () -> updatePluginService.replacePlugin(replacement, previous));

        assertEquals(PluginStatusEnum.STOP_FAILED, pluginState.getState(oldPlugin));
        verify(operations, never()).start(oldPlugin);
        verify(operations, never()).remove(oldPlugin);
        verify(pluginInstallService, never()).savePluginForUpdate(replacement);
        verify(pluginService, never()).removePluginVersion(oldPlugin);
    }

    @Test
    void whenReplacementCannotUnloadThenPreserveItsArchiveAndDoNotRestartOldVersion() {
        PluginDTO oldPlugin = createPlugin();
        oldPlugin.setVersion("0.9");
        PluginDTO replacement = createPlugin();
        pluginState.addPlugin(oldPlugin);
        pluginState.setState(oldPlugin, PluginStatusEnum.ON);
        when(operations.stop(oldPlugin)).thenAnswer(invocation -> {
            pluginState.setState(oldPlugin, PluginStatusEnum.OFF);
            return true;
        });
        when(operations.start(replacement)).thenAnswer(invocation -> {
            pluginState.setState(replacement, PluginStatusEnum.STOP_FAILED);
            return false;
        });
        doThrow(new IllegalStateException("Runtime retained")).when(operations).remove(replacement);

        var previous = List.of(oldPlugin);
        assertThrows(IllegalStateException.class,
                () -> updatePluginService.replacePlugin(replacement, previous));

        assertEquals(PluginStatusEnum.STOP_FAILED, pluginState.getState(replacement));
        verify(operations, never()).start(oldPlugin);
        verify(pluginService, never()).removePluginVersion(replacement);
        verify(pluginService, never()).removePluginVersion(oldPlugin);
    }

    @Test
    void whenConcurrentReleaseUpdateFindsExistingVersionThenPropagateOperationFailure() {
        PluginDTO replacement = createPlugin();
        pluginState.addPlugin(replacement);
        when(pluginManager.executeArtifactOperation(any(PluginDTO.class), any())).thenAnswer(invocation -> {
            Consumer<ArtifactOperations> action = invocation.getArgument(1);
            return CompletableFuture.runAsync(() -> action.accept(operations), Runnable::run);
        });

        List<PluginDTO> previousVersions = List.of();
        var failure = assertThrows(IllegalStateException.class,
                () -> updatePluginService.replacePlugin(replacement, previousVersions));

        assertTrue(failure.getMessage().contains("Replacement version is already installed"));
        verify(pluginInstallService, never()).savePluginForUpdate(replacement);
    }

    @Test
    void whenArtifactOperationFailsWithCheckedCauseThenPreserveCompletionException() {
        PluginDTO replacement = createPlugin();
        IOException cause = new IOException("Artifact operation failed");
        when(pluginManager.executeArtifactOperation(any(PluginDTO.class), any()))
                .thenReturn(CompletableFuture.failedFuture(cause));

        List<PluginDTO> previousVersions = List.of();
        var failure = assertThrows(CompletionException.class,
                () -> updatePluginService.replacePlugin(replacement, previousVersions));

        assertSame(cause, failure.getCause());
    }

    @Test
    void whenRollbackCannotRestartPreviousVersionThenPreserveBothFailures() {
        PluginDTO replacement = createPlugin();
        PluginDTO previous = replacement.forInstalledVersion("0.9");
        pluginState.addPlugin(previous);
        pluginState.setState(previous, PluginStatusEnum.ON);
        when(operations.stop(previous)).thenAnswer(invocation -> {
            pluginState.setState(previous, PluginStatusEnum.OFF);
            return true;
        });

        var previousVersions = List.of(previous);
        var failure = assertThrows(IllegalStateException.class,
                () -> updatePluginService.replacePlugin(replacement, previousVersions));

        assertTrue(failure.getMessage().contains("Updated plugin could not be started"));
        assertEquals(1, failure.getSuppressed().length);
        assertTrue(failure.getSuppressed()[0].getMessage().contains("Could not restore plugin"));
        verify(operations).start(previous);
        verify(pluginService, never()).removePluginVersion(previous);
    }

    private PluginDTO createPlugin() {
        return new PluginDTO(new Plugin("com.example", "artifact-name", "", "1.0", "", ""));
    }
}
