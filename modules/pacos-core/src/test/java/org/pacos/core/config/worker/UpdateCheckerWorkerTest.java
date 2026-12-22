package org.pacos.core.config.worker;

import java.util.Optional;
import java.util.concurrent.CompletableFuture;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;
import org.pacos.core.system.service.AutoUpdateService;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class UpdateCheckerWorkerTest {

    @Mock
    private AutoUpdateService autoUpdateService;

    @BeforeEach
    void setUp() {
        MockitoAnnotations.openMocks(this);
    }


    @Test
    void whenCreateUpdateCheckerWorkerThenNoExceptionsThrown() {
        assertDoesNotThrow(() -> new UpdateCheckerWorker(autoUpdateService));
    }

    @Test
    void whenTriggerTaskThenDownloadNewVersionIfAvailable() {
        when(autoUpdateService.updatePluginsInBackground(false))
                .thenReturn(CompletableFuture.completedFuture(Optional.empty()));
        when(autoUpdateService.updateSystemInBackground(false)).thenReturn(CompletableFuture.completedFuture(Optional.empty()));
        new UpdateCheckerWorker(autoUpdateService).runCheckTask();
        verify(autoUpdateService).updatePluginsInBackground(false);
        verify(autoUpdateService).updateSystemInBackground(false);
    }

    @Test
    void whenPluginUpdateFailsThenStillCheckForSystemUpdates() {
        when(autoUpdateService.updatePluginsInBackground(false))
                .thenReturn(CompletableFuture.failedFuture(new IllegalStateException("Update failed")));
        when(autoUpdateService.updateSystemInBackground(false)).thenReturn(CompletableFuture.completedFuture(Optional.empty()));

        new UpdateCheckerWorker(autoUpdateService).runCheckTask();

        verify(autoUpdateService).updateSystemInBackground(false);
    }
}
