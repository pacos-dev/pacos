package org.pacos.core.system.service;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.pacos.base.event.ModuleEvent;
import org.pacos.config.repository.data.ModuleConfiguration;
import org.pacos.core.component.plugin.dto.PluginDTO;
import org.pacos.core.component.plugin.event.CheckAvailableSystemUpdateEvent;
import org.pacos.core.component.plugin.service.PluginUpdateService;
import org.pacos.core.component.plugin.service.PluginVersionChecker;
import org.pacos.core.component.plugin.service.data.PluginUpdateResult;
import org.pacos.core.component.plugin.service.data.PluginsToUpdate;
import org.pacos.core.component.registry.proxy.RegistryProxy;
import org.pacos.core.component.registry.service.RegistryName;
import org.pacos.core.component.session.service.ServiceListener;
import org.pacos.core.system.event.RestartSystemEvent;
import org.pacos.core.system.service.data.SystemUpdateResult;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AutoUpdateServiceTest {

    private AutoUpdateService autoUpdateService;
    private SystemUpdateService systemUpdateService;
    private PluginVersionChecker pluginVersionChecker;
    private RegistryProxy registryProxy;
    private PluginUpdateService pluginUpdateService;

    @BeforeEach
    void setUp() {
        systemUpdateService = mock(SystemUpdateService.class);
        pluginVersionChecker = mock(PluginVersionChecker.class);
        registryProxy = mock(RegistryProxy.class);
        pluginUpdateService = mock(PluginUpdateService.class);
        when(registryProxy.readRegistryOrDefault(RegistryName.SYSTEM_VERSION, "1.0")).thenReturn("1.0.0");
        autoUpdateService = new AutoUpdateService(systemUpdateService, pluginVersionChecker, registryProxy, pluginUpdateService, Runnable::run);
    }

    @Test
    void whenCallSubmitWithErrorThenCompleteExceptionallyAndReleaseOperation() {
        var failure = new AssertionError("Unexpected JVM failure");

        var result = autoUpdateService.submit("Testing error handling", () -> {
            throw failure;
        });

        var exception = org.junit.jupiter.api.Assertions.assertThrows(
                java.util.concurrent.CompletionException.class, result::join);
        assertEquals(failure, exception.getCause());
        assertTrue(autoUpdateService.getActiveOperation().isEmpty());
        assertEquals("recovered", autoUpdateService.submit("Retry", () -> "recovered").join());
    }

    @Test
    void whenUpdateSystemAndAutoUpdateEnabledThenReturnSystemUpdateResult() {
        ModuleConfiguration moduleConfiguration = mock(ModuleConfiguration.class);
        SystemUpdateResult updateResult = new SystemUpdateResult("1.0", "1.1");

        when(registryProxy.readBoolean(RegistryName.AUTO_UPDATE_ENABLED, false)).thenReturn(true);
        when(systemUpdateService.updateSystem(moduleConfiguration)).thenReturn(updateResult);
        when(moduleConfiguration.version()).thenReturn("1.0.0");

        try (MockedStatic<CheckAvailableSystemUpdateEvent> mockedCheckEvent = mockStatic(CheckAvailableSystemUpdateEvent.class)) {
            mockedCheckEvent.when(() -> CheckAvailableSystemUpdateEvent.fireEvent(registryProxy)).thenReturn(moduleConfiguration);

            Optional<SystemUpdateResult> result = autoUpdateService.updateSystem(false);

            assertTrue(result.isPresent());
            assertEquals(updateResult, result.get());
        }
    }

    @Test
    void whenAutomaticUpdateWouldChangeMajorVersionThenSkipSystemUpdate() {
        ModuleConfiguration moduleConfiguration = mock(ModuleConfiguration.class);
        when(moduleConfiguration.version()).thenReturn("4.0.0");
        when(registryProxy.readBoolean(RegistryName.AUTO_UPDATE_ENABLED, false)).thenReturn(true);
        when(registryProxy.readRegistryOrDefault(RegistryName.SYSTEM_VERSION, "1.0")).thenReturn("3.9.9");

        try (MockedStatic<CheckAvailableSystemUpdateEvent> mockedCheckEvent = mockStatic(CheckAvailableSystemUpdateEvent.class)) {
            mockedCheckEvent.when(() -> CheckAvailableSystemUpdateEvent.fireEvent(registryProxy)).thenReturn(moduleConfiguration);

            Optional<SystemUpdateResult> result = autoUpdateService.updateSystem(false);

            assertFalse(result.isPresent());
            verify(systemUpdateService, never()).updateSystem(moduleConfiguration);
        }
    }

    @Test
    void whenManualUpdateWouldChangeMajorVersionThenAllowSystemUpdate() {
        ModuleConfiguration moduleConfiguration = mock(ModuleConfiguration.class);
        SystemUpdateResult updateResult = new SystemUpdateResult("3.9.9", "4.0.0");
        when(moduleConfiguration.version()).thenReturn("4.0.0");
        when(registryProxy.readBoolean(RegistryName.AUTO_UPDATE_ENABLED, false)).thenReturn(false);
        when(registryProxy.readRegistryOrDefault(RegistryName.SYSTEM_VERSION, "1.0")).thenReturn("3.9.9");
        when(systemUpdateService.updateSystem(moduleConfiguration)).thenReturn(updateResult);

        try (MockedStatic<CheckAvailableSystemUpdateEvent> mockedCheckEvent = mockStatic(CheckAvailableSystemUpdateEvent.class)) {
            mockedCheckEvent.when(() -> CheckAvailableSystemUpdateEvent.fireEvent(registryProxy)).thenReturn(moduleConfiguration);

            Optional<SystemUpdateResult> result = autoUpdateService.updateSystem(true);

            assertTrue(result.isPresent());
            assertEquals(updateResult, result.get());
            verify(systemUpdateService).updateSystem(moduleConfiguration);
        }
    }

    @Test
    void whenAutomaticUpdateChangesTwoDigitMinorVersionThenAllowSystemUpdate() {
        ModuleConfiguration moduleConfiguration = mock(ModuleConfiguration.class);
        SystemUpdateResult updateResult = new SystemUpdateResult("3.9.9", "3.10.0");
        when(moduleConfiguration.version()).thenReturn("3.10.0");
        when(registryProxy.readBoolean(RegistryName.AUTO_UPDATE_ENABLED, false)).thenReturn(true);
        when(registryProxy.readRegistryOrDefault(RegistryName.SYSTEM_VERSION, "1.0")).thenReturn("3.9.9");
        when(systemUpdateService.updateSystem(moduleConfiguration)).thenReturn(updateResult);

        try (MockedStatic<CheckAvailableSystemUpdateEvent> mockedCheckEvent = mockStatic(CheckAvailableSystemUpdateEvent.class)) {
            mockedCheckEvent.when(() -> CheckAvailableSystemUpdateEvent.fireEvent(registryProxy)).thenReturn(moduleConfiguration);

            Optional<SystemUpdateResult> result = autoUpdateService.updateSystem(false);

            assertTrue(result.isPresent());
            assertEquals(updateResult, result.get());
            verify(systemUpdateService).updateSystem(moduleConfiguration);
        }
    }

    @Test
    void whenUpdateSystemAndAutoUpdateDisabledThenReturnEmpty() {
        when(registryProxy.readBoolean(RegistryName.AUTO_UPDATE_ENABLED, false)).thenReturn(false);

        try (MockedStatic<CheckAvailableSystemUpdateEvent> mockedCheckEvent = mockStatic(CheckAvailableSystemUpdateEvent.class)) {
            mockedCheckEvent.when(() -> CheckAvailableSystemUpdateEvent.fireEvent(registryProxy)).thenReturn(mock(ModuleConfiguration.class));

            Optional<SystemUpdateResult> result = autoUpdateService.updateSystem(false);

            assertFalse(result.isPresent());
        }
    }

    @Test
    void whenCheckIfUpdateAvailableThenReturnTrueIfUpdatesExist() {
        PluginsToUpdate pluginsToUpdate = mock(PluginsToUpdate.class);
        when(pluginsToUpdate.plugins()).thenReturn(Collections.emptyList());
        when(pluginVersionChecker.checkPluginsToUpdate()).thenReturn(pluginsToUpdate);
        when(registryProxy.isSystemToUpdate()).thenReturn(true);

        try (MockedStatic<CheckAvailableSystemUpdateEvent> mockedCheckEvent = mockStatic(CheckAvailableSystemUpdateEvent.class)) {
            mockedCheckEvent.when(() -> CheckAvailableSystemUpdateEvent.fireEvent(registryProxy)).thenReturn(mock(ModuleConfiguration.class));

            boolean result = autoUpdateService.checkIfUpdateAvailable();

            assertTrue(result);
        }
    }

    @Test
    void whenCheckIfUpdateAvailableThenReturnFalseIfNoUpdatesExist() {
        PluginsToUpdate pluginsToUpdate = mock(PluginsToUpdate.class);
        when(pluginsToUpdate.plugins()).thenReturn(Collections.emptyList());
        when(pluginVersionChecker.checkPluginsToUpdate()).thenReturn(pluginsToUpdate);
        when(registryProxy.isSystemToUpdate()).thenReturn(false);

        try (MockedStatic<CheckAvailableSystemUpdateEvent> mockedCheckEvent = mockStatic(CheckAvailableSystemUpdateEvent.class)) {
            mockedCheckEvent.when(() -> CheckAvailableSystemUpdateEvent.fireEvent(registryProxy)).thenReturn(mock(ModuleConfiguration.class));

            boolean result = autoUpdateService.checkIfUpdateAvailable();

            assertFalse(result);
        }
    }

    @Test
    void whenUpdateSystemWithValidInputsThenDelegateToSystemUpdateService() {
        ModuleConfiguration systemConfiguration = mock(ModuleConfiguration.class);
        SystemUpdateResult result = new SystemUpdateResult("1.0", "1.1");

        when(systemUpdateService.updateSystem(systemConfiguration)).thenReturn(result);
        when(systemConfiguration.version()).thenReturn("1.0.0");

        assertEquals(result, autoUpdateService.updateSystem(systemConfiguration));

        verify(systemUpdateService).updateSystem(systemConfiguration);
    }

    @Test
    void whenUpdateSystemWithNoUpdatesThenReturnEmptyOptional() {
        ModuleConfiguration systemConfiguration = mock(ModuleConfiguration.class);
        SystemUpdateResult versionUpdateResult = mock(SystemUpdateResult.class);

        when(systemUpdateService.updateSystem(systemConfiguration)).thenReturn(versionUpdateResult);
        when(systemConfiguration.version()).thenReturn("1.0.0");

        autoUpdateService.updateSystem(systemConfiguration);

        verify(registryProxy, never()).saveRegistry(RegistryName.RESTART_REQUIRED, true);
        verify(registryProxy, never()).saveRegistry(RegistryName.LAST_UPDATE_TIME, System.currentTimeMillis());
    }
    @Test
    void whenUpdatePluginsPartiallySucceedsThenRetainFailedUpdateCount() {
        var request = mock(PluginsToUpdate.class);
        var updated = mock(PluginDTO.class);
        var failed = mock(PluginDTO.class);
        var result = new PluginUpdateResult(List.of(updated), List.of(failed));
        when(pluginUpdateService.updatePlugins(request)).thenReturn(result);

        assertEquals(result, autoUpdateService.updatePlugins(request));

        verify(registryProxy).saveRegistry(RegistryName.AVAILABLE_PLUGINS_COUNT_TO_UPDATE, 1);
    }
    @Test
    void whenPluginCheckFailsThenStillDetectSystemUpdate() {
        when(pluginVersionChecker.checkPluginsToUpdate()).thenThrow(new IllegalStateException("Repository unavailable"));
        when(registryProxy.isSystemToUpdate()).thenReturn(true);
        try (MockedStatic<CheckAvailableSystemUpdateEvent> event = mockStatic(CheckAvailableSystemUpdateEvent.class)) {
            assertTrue(autoUpdateService.checkIfUpdateAvailable());
            event.verify(() -> CheckAvailableSystemUpdateEvent.fireEvent(registryProxy));
        }
    }

    @Test
    void whenSystemCheckFailsThenStillDetectPluginUpdate() {
        var request = mock(PluginsToUpdate.class);
        when(request.plugins()).thenReturn(List.of(mock(PluginDTO.class)));
        when(pluginVersionChecker.checkPluginsToUpdate()).thenReturn(request);
        try (MockedStatic<CheckAvailableSystemUpdateEvent> event = mockStatic(CheckAvailableSystemUpdateEvent.class)) {
            event.when(() -> CheckAvailableSystemUpdateEvent.fireEvent(registryProxy))
                    .thenThrow(new IllegalStateException("Repository unavailable"));
            assertTrue(autoUpdateService.checkIfUpdateAvailable());
        }
    }
    @Test
    void whenOperationIsQueuedThenRejectConcurrentUpdateAndReleaseAfterCompletion() {
        var tasks = new ArrayList<Runnable>();
        var service = new AutoUpdateService(systemUpdateService, pluginVersionChecker, registryProxy, pluginUpdateService, tasks::add);
        var first = service.checkIfUpdateAvailableInBackground();
        assertTrue(service.getActiveOperation().isPresent());
        assertTrue(service.updateSystemInBackground(true).isCompletedExceptionally());
        assertEquals(1, tasks.size());
        tasks.getFirst().run();
        assertTrue(first.isDone());
        assertTrue(service.getActiveOperation().isEmpty());
    }

    @Test
    void whenManualUpdateCommitsWithoutUiThenRequestRestartFromWorker() {
        var tasks = new ArrayList<Runnable>();
        var service = new AutoUpdateService(systemUpdateService, pluginVersionChecker, registryProxy, pluginUpdateService, tasks::add);
        var configuration = mock(ModuleConfiguration.class);
        when(systemUpdateService.updateSystem(configuration)).thenReturn(new SystemUpdateResult("1.0", "1.1"));

        try (var check = mockStatic(CheckAvailableSystemUpdateEvent.class);
             var sessions = mockStatic(ServiceListener.class);
             var restart = mockStatic(RestartSystemEvent.class)) {
            check.when(() -> CheckAvailableSystemUpdateEvent.fireEvent(registryProxy)).thenReturn(configuration);
            restart.when(RestartSystemEvent::fireEvent).thenReturn(true);

            var update = service.updateAndRestartSystemInBackground();
            assertFalse(update.isDone());
            restart.verifyNoInteractions();
            tasks.getFirst().run();

            assertEquals(ManualUpdateOutcome.RESTART_REQUESTED, update.join());
            sessions.verify(() -> ServiceListener.notifyAll(ModuleEvent.RESTART_REQUIRED, null));
            restart.verify(RestartSystemEvent::fireEvent);
        }
    }

    @Test
    void whenManualUpdateFindsSameVersionThenSkipRestart() {
        var configuration = mock(ModuleConfiguration.class);
        when(systemUpdateService.updateSystem(configuration)).thenReturn(new SystemUpdateResult("1.0", "1.0"));

        try (var check = mockStatic(CheckAvailableSystemUpdateEvent.class);
             var restart = mockStatic(RestartSystemEvent.class)) {
            check.when(() -> CheckAvailableSystemUpdateEvent.fireEvent(registryProxy)).thenReturn(configuration);

            assertEquals(ManualUpdateOutcome.NO_UPDATE, autoUpdateService.updateAndRestartSystemInBackground().join());
            restart.verifyNoInteractions();
        }
    }

    @Test
    void whenWorkerIsBlockedThenCallerRemainsResponsiveAndConcurrentUpdateIsRejected() throws Exception {
        var started = new java.util.concurrent.CountDownLatch(1);
        var release = new java.util.concurrent.CountDownLatch(1);
        try (var executor = java.util.concurrent.Executors.newSingleThreadExecutor()) {
            var service = new AutoUpdateService(systemUpdateService, pluginVersionChecker, registryProxy, pluginUpdateService, executor);
            try {
                var update = service.submit("System update", () -> {
                    started.countDown();
                    try {
                        if (!release.await(5, java.util.concurrent.TimeUnit.SECONDS)) {
                            throw new IllegalStateException("Timed out");
                        }
                    } catch (InterruptedException exception) {
                        Thread.currentThread().interrupt();
                        throw new IllegalStateException(exception);
                    }
                    return "done";
                });
                assertTrue(started.await(5, java.util.concurrent.TimeUnit.SECONDS));
                assertFalse(update.isDone());
                assertTrue(service.updatePluginsInBackground(true).isCompletedExceptionally());
                assertTrue(service.getActiveOperation().isPresent());
                release.countDown();
                assertEquals("done", update.get(5, java.util.concurrent.TimeUnit.SECONDS));
                assertTrue(service.getActiveOperation().isEmpty());
            } finally {
                release.countDown();
            }
        }
    }

    @Test
    void whenCancelReturnedFutureThenReleaseOperationAfterWorkerFinishes() {
        var tasks = new ArrayList<Runnable>();
        var service = new AutoUpdateService(systemUpdateService, pluginVersionChecker, registryProxy, pluginUpdateService, tasks::add);
        var result = service.submit("Update", () -> "done");
        result.cancel(false);
        assertTrue(service.getActiveOperation().isPresent());
        tasks.getFirst().run();
        assertTrue(service.getActiveOperation().isEmpty());
    }

}
