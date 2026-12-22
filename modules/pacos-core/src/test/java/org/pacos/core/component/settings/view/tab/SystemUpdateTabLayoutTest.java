package org.pacos.core.component.settings.view.tab;

import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.UI;
import com.vaadin.flow.function.SerializableRunnable;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

import org.config.VaadinMock;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.pacos.base.event.ModuleEvent;
import org.pacos.base.event.UISystem;
import org.pacos.base.session.UserSession;
import org.pacos.base.utils.component.ButtonUtils;
import org.pacos.base.utils.notification.NotificationUtils;
import org.pacos.core.component.plugin.dto.PluginDTO;
import org.pacos.core.component.plugin.service.data.PluginUpdateResult;
import org.pacos.core.component.registry.proxy.RegistryProxy;
import org.pacos.core.component.registry.service.RegistryName;
import org.pacos.core.component.security.SystemPermissions;
import org.pacos.core.system.service.AutoUpdateService;
import org.pacos.core.system.service.ManualUpdateOutcome;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SystemUpdateTabLayoutTest {

    private RegistryProxy registryProxy;
    private AutoUpdateService autoUpdateService;

    @BeforeEach
    void setUp() {
        this.registryProxy = mock(RegistryProxy.class);
        this.autoUpdateService = mock(AutoUpdateService.class);

        when(registryProxy.readBoolean(RegistryName.AUTO_UPDATE_ENABLED, false)).thenReturn(false);
        when(registryProxy.readRegistry(RegistryName.AVAILABLE_PLUGINS_COUNT_TO_UPDATE, Integer.class, 0)).thenReturn(0);
        when(registryProxy.isSystemToUpdate()).thenReturn(false);

        when(registryProxy.readRegistryOrDefault(RegistryName.SYSTEM_VERSION, "1.0")).thenReturn("1.0");
        when(registryProxy.readRegistryOrDefault(RegistryName.AVAILABLE_SYSTEM_VERSION, "1.1")).thenReturn("1.0");
        when(registryProxy.readTime(RegistryName.LAST_UPDATE_TIME, "---")).thenReturn("---");
        when(registryProxy.readTime(RegistryName.LAST_UPDATE_CHECK_TIME, "---")).thenReturn("---");
    }

    @Test
    void whenInitializeWhenSystemNotToUpdateThenNoExceptions() {
        assertDoesNotThrow(() -> new SystemUpdateTabLayout(registryProxy, autoUpdateService));
    }

    @Test
    void whenInitializeWhenSystemToUpdateThenNoExceptions() {
        when(registryProxy.isSystemToUpdate()).thenReturn(true);
        when(registryProxy.readRegistry(RegistryName.AVAILABLE_PLUGINS_COUNT_TO_UPDATE, Integer.class, 0)).thenReturn(1);

        assertDoesNotThrow(() -> new SystemUpdateTabLayout(registryProxy, autoUpdateService));
    }

    @Test
    void whenCheckUpdateTrueThenNotifySystem() {
        when(autoUpdateService.checkIfUpdateAvailableInBackground()).thenReturn(CompletableFuture.completedFuture(true));
        VaadinMock.mockSystem();
        //when
        attachedLayoutForCheck().checkUpdateBtnClickEvent();
        //then
        verify(UISystem.getCurrent()).notify(ModuleEvent.UPDATE_AVAILABLE);
    }

    @Test
    void whenCheckUpdateFalseThenShowNotification() {
        when(autoUpdateService.checkIfUpdateAvailableInBackground()).thenReturn(CompletableFuture.completedFuture(false));
        //when
        try (MockedStatic<NotificationUtils> utils = mockStatic(NotificationUtils.class)) {
            utils.when(() -> NotificationUtils.info(any())).thenAnswer(invocationOnMock -> null);
            attachedLayoutForCheck().checkUpdateBtnClickEvent();
            //then
            utils.verify(() -> NotificationUtils.info(any()));
        }
    }

    @Test
    void whenUserSetCheckBoxToTrueThenSaveAutoUpdateConfiguration() {
        try (MockedStatic<NotificationUtils> utils = mockStatic(NotificationUtils.class)) {
            utils.when(() -> NotificationUtils.success(any())).thenAnswer(invocationOnMock -> null);
            //when
            new SystemUpdateTabLayout(registryProxy, autoUpdateService).saveRegistryValue(RegistryName.AUTO_UPDATE_ENABLED, true);
            //then
            verify(registryProxy).saveRegistry(RegistryName.AUTO_UPDATE_ENABLED, true);
        }
    }

    @Test
    void whenUserSetCheckBoxToFalseThenSaveAutoUpdateConfiguration() {
        try (MockedStatic<NotificationUtils> utils = mockStatic(NotificationUtils.class)) {
            utils.when(() -> NotificationUtils.success(any())).thenAnswer(invocationOnMock -> null);
            //when
            new SystemUpdateTabLayout(registryProxy, autoUpdateService).saveRegistryValue(RegistryName.AUTO_UPDATE_ENABLED, false);
            //then
            verify(registryProxy).saveRegistry(RegistryName.AUTO_UPDATE_ENABLED, false);
        }
    }

    @Test
    void whenRestartFailsAfterUpdateThenReportManualRestart() {
        when(autoUpdateService.updateAndRestartSystemInBackground())
                .thenReturn(CompletableFuture.completedFuture(ManualUpdateOutcome.RESTART_FAILED));

        try (var notifications = mockStatic(NotificationUtils.class)) {
            attachedLayoutForCheck().updateSystemBtnClickEvent();
            notifications.verify(() -> NotificationUtils.error(
                    "System updated, but automatic restart failed. Restart PacOS manually."));
        }
    }

    @Test
    void whenNoUpdateSystemThenShowNotification() {
        VaadinMock.mockSystem();
        when(autoUpdateService.updateAndRestartSystemInBackground())
                .thenReturn(CompletableFuture.completedFuture(ManualUpdateOutcome.NO_UPDATE));
        //when
        try (MockedStatic<NotificationUtils> utils = mockStatic(NotificationUtils.class)) {
            utils.when(() -> NotificationUtils.info(any())).thenAnswer(invocationOnMock -> null);
            //when
            attachedLayoutForCheck().updateSystemBtnClickEvent();
            utils.verify(() -> NotificationUtils.info(any()));
        }

    }

    @Test
    void whenManualUpdateIsPendingThenReturnImmediatelyAndReportFailureInUi() {
        VaadinMock.mockSystem();
        when(UserSession.getCurrent().hasPermission(SystemPermissions.SYSTEM_AUTO_UPDATE)).thenReturn(true);
        when(registryProxy.readRegistry(RegistryName.AVAILABLE_PLUGINS_COUNT_TO_UPDATE, Integer.class, 0)).thenReturn(1);
        var result = new CompletableFuture<Optional<PluginUpdateResult>>();
        when(autoUpdateService.updatePluginsInBackground(true)).thenReturn(result);
        UI ui = UI.getCurrent();
        var commands = new ArrayList<SerializableRunnable>();
        doAnswer(invocation -> (SerializableRunnable) () -> commands.add(invocation.getArgument(0)))
                .when(ui).accessLater(any(SerializableRunnable.class), any(SerializableRunnable.class));
        var layout = spy(new SystemUpdateTabLayout(registryProxy, autoUpdateService));
        doReturn(Optional.of(ui)).when(layout).getUI();
        ButtonUtils button = layout.getChildren().flatMap(Component::getChildren)
                .filter(ButtonUtils.class::isInstance).map(ButtonUtils.class::cast)
                .filter(candidate -> "Update plugins".equals(candidate.getText())).findFirst().orElseThrow();

        layout.updatePluginBtnClickEvent();
        layout.updatePluginBtnClickEvent();

        assertFalse(button.isEnabled());
        assertFalse(result.isDone());
        verify(autoUpdateService).updatePluginsInBackground(true);

        result.complete(Optional.of(new PluginUpdateResult(List.of(), List.of(new PluginDTO()))));

        assertFalse(button.isEnabled());
        try (MockedStatic<NotificationUtils> notification = mockStatic(NotificationUtils.class)) {
            commands.getFirst().run();
            notification.verify(() -> NotificationUtils.error("Failed plugin updates: 1"));
        }
        assertTrue(button.isEnabled());
    }

    @Test
    void whenGetSearchIndexThenReturnNotEmptyString(){
        assertNotNull(SystemUpdateTabLayout.getSearchIndex());
    }

    @Test
    void whenSearchIndexContainsAdjacentTermsThenTheyAreSeparated() {
        assertFalse(SystemUpdateTabLayout.getSearchIndex().toLowerCase().contains("sa"));
    }

    @Test
    void whenCheckFailsThenReportError() {
        when(autoUpdateService.checkIfUpdateAvailableInBackground()).thenReturn(CompletableFuture.failedFuture(new IllegalStateException()));
        try (var notification = mockStatic(NotificationUtils.class)) {
            attachedLayoutForCheck().checkUpdateBtnClickEvent();
            notification.verify(() -> NotificationUtils.error("Update check failed"));
        }
    }

    @Test
    void whenSystemUpdateFailsThenReportErrorWithoutRestart() {
        when(autoUpdateService.updateAndRestartSystemInBackground())
                .thenReturn(CompletableFuture.failedFuture(new IllegalStateException()));
        try (var notification = mockStatic(NotificationUtils.class)) {
            attachedLayoutForCheck().updateSystemBtnClickEvent();
            notification.verify(() -> NotificationUtils.error("System update failed"));
        }
        verify(registryProxy, never()).saveRegistry(RegistryName.RESTART_REQUIRED, true);
    }

    @Test
    void whenPluginUpdateSucceedsThenReportUpdatedCount() {
        var layout = attachedLayoutForCheck();
        when(autoUpdateService.updatePluginsInBackground(true)).thenReturn(CompletableFuture.completedFuture(
                Optional.of(new PluginUpdateResult(List.of(new PluginDTO()), List.of()))));
        try (var notification = mockStatic(NotificationUtils.class)) {
            layout.updatePluginBtnClickEvent();
            notification.verify(() -> NotificationUtils.info("Updated plugins: 1"));
        }
    }

    @Test
    void whenCheckAlreadyRunningThenDoNotSubmitAgain() {
        when(autoUpdateService.getActiveOperation()).thenReturn(Optional.of("Checking"));
        var layout = attachedLayoutForCheck();
        layout.checkUpdateBtnClickEvent();
        when(autoUpdateService.getActiveOperation()).thenReturn(Optional.empty());
        layout.checkUpdateBtnClickEvent();
        verify(autoUpdateService, never()).checkIfUpdateAvailableInBackground();
    }

    @Test
    void whenSystemUpdateIsPendingThenReturnWithoutWaitingAndPreventDuplicateSubmission() {
        var result = new CompletableFuture<ManualUpdateOutcome>();
        when(autoUpdateService.updateAndRestartSystemInBackground()).thenReturn(result);
        var layout = attachedLayoutForCheck();
        var button = layout.getChildren().flatMap(Component::getChildren)
                .filter(ButtonUtils.class::isInstance).map(ButtonUtils.class::cast)
                .filter(candidate -> "Update system now and restart".equals(candidate.getText())).findFirst().orElseThrow();
        layout.updateSystemBtnClickEvent();
        layout.updateSystemBtnClickEvent();
        assertFalse(result.isDone());
        assertFalse(button.isEnabled());
        verify(autoUpdateService).updateAndRestartSystemInBackground();
        try (var notifications = mockStatic(NotificationUtils.class)) {
            result.completeExceptionally(new IllegalStateException("Transfer failed"));
            notifications.verify(() -> NotificationUtils.error("System update failed"));
        }
        assertTrue(button.isEnabled());
    }

    private SystemUpdateTabLayout attachedLayoutForCheck() {
        VaadinMock.mockSystem();
        when(UserSession.getCurrent().hasPermission(SystemPermissions.SYSTEM_RESTART)).thenReturn(true);
        when(UserSession.getCurrent().hasPermission(SystemPermissions.SYSTEM_AUTO_UPDATE)).thenReturn(true);
        UI ui = UI.getCurrent();
        doAnswer(invocation -> (SerializableRunnable) invocation.getArgument(0))
                .when(ui).accessLater(any(SerializableRunnable.class), any(SerializableRunnable.class));
        var layout = spy(new SystemUpdateTabLayout(registryProxy, autoUpdateService));
        doReturn(Optional.of(ui)).when(layout).getUI();
        return layout;
    }
}
