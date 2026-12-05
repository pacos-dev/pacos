package org.pacos.core.system.event;

import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.pacos.base.component.setting.SettingTab;
import org.pacos.base.event.OpenSettingsRequest;
import org.pacos.base.session.UserSession;
import org.pacos.base.utils.notification.NotificationUtils;
import org.pacos.base.window.DesktopWindow;
import org.pacos.base.window.manager.WindowManager;
import org.pacos.core.component.plugin.manager.PluginResource;
import org.pacos.core.component.security.SystemPermissions;
import org.pacos.core.component.settings.view.PanelSettings;
import org.pacos.core.component.settings.view.config.SettingsConfig;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class OpenSettingsEventTest {

    private static final String TAB_ID = "settings.test";
    private WindowManager manager;
    private UserSession session;
    private PanelSettings settings;
    private SettingTab tab;

    @BeforeEach
    void setUp() {
        manager = mock(WindowManager.class);
        session = mock(UserSession.class);
        settings = mock(PanelSettings.class);
        tab = mock(SettingTab.class);
        when(session.hasPermission(SystemPermissions.SETTINGS_PLUGIN_VISIBLE)).thenReturn(true);
        when(tab.getId()).thenReturn(TAB_ID);
        when(settings.selectTab(TAB_ID)).thenReturn(true);
    }

    @Test
    void whenFireEventWithoutPermissionThenDoNotOpenSettings() {
        when(session.hasPermission(SystemPermissions.SETTINGS_PLUGIN_VISIBLE)).thenReturn(false);
        try (var resources = mockStatic(PluginResource.class);
             var notifications = mockStatic(NotificationUtils.class)) {
            OpenSettingsEvent.fireEvent(manager, session, new OpenSettingsRequest(TAB_ID));

            resources.verifyNoInteractions();
            verifyNoInteractions(manager);
            notifications.verify(() -> NotificationUtils.info("Settings page is unavailable"));
        }
    }

    @Test
    void whenFireEventForMissingTabThenDoNotOpenSettings() {
        try (var resources = mockStatic(PluginResource.class);
             var notifications = mockStatic(NotificationUtils.class)) {
            resources.when(() -> PluginResource.loadAvailableSettingTabs(session)).thenReturn(Set.of());

            OpenSettingsEvent.fireEvent(manager, session, new OpenSettingsRequest(TAB_ID));

            verifyNoInteractions(manager);
            notifications.verify(() -> NotificationUtils.info("Settings page is unavailable"));
        }
    }

    @Test
    void whenFireEventForDuplicateTabIdThenDoNotOpenSettings() {
        var duplicate = mock(SettingTab.class);
        when(duplicate.getId()).thenReturn(TAB_ID);
        try (var resources = mockStatic(PluginResource.class);
             var notifications = mockStatic(NotificationUtils.class)) {
            resources.when(() -> PluginResource.loadAvailableSettingTabs(session)).thenReturn(Set.of(tab, duplicate));

            OpenSettingsEvent.fireEvent(manager, session, new OpenSettingsRequest(TAB_ID));

            verifyNoInteractions(manager);
            notifications.verify(() -> NotificationUtils.info("Settings page is unavailable"));
        }
    }

    @Test
    void whenFireEventWithoutExistingWindowThenOpenSelectAndShowSettings() {
        when(manager.getInitializedWindowsOfClass(PanelSettings.class)).thenReturn(List.of());
        when(manager.showWindow(SettingsConfig.class)).thenReturn(settings);
        fireAllowedRequest(new OpenSettingsRequest(TAB_ID));

        verify(manager).showWindow(SettingsConfig.class);
        verify(settings).selectTab(TAB_ID);
        verify(manager).showAndMoveToFront(settings);
    }

    @Test
    void whenFireEventFromExistingSettingsThenReuseWindowWithoutClosingIt() {
        when(manager.getInitializedWindowsOfClass(PanelSettings.class)).thenReturn(List.of(settings));
        fireAllowedRequest(new OpenSettingsRequest(TAB_ID, settings));

        verify(manager, never()).showWindow(SettingsConfig.class);
        verify(settings, never()).shutDown();
        verify(settings).selectTab(TAB_ID);
        verify(manager).showAndMoveToFront(settings);
    }

    @Test
    void whenFireEventFromRegisteredSourceThenCloseSourceAndShowSettings() {
        var source = mock(DesktopWindow.class);
        when(manager.getInitializedWindowsOfClass(PanelSettings.class)).thenReturn(List.of(settings));
        when(manager.getAllInitializedWindows()).thenReturn(List.of(source, settings));

        fireAllowedRequest(new OpenSettingsRequest(TAB_ID, source));

        verify(source).shutDown();
        verify(settings).selectTab(TAB_ID);
        verify(manager).showAndMoveToFront(settings);
    }

    @Test
    void whenFireEventFromUnregisteredSourceThenDoNotCloseSource() {
        var source = mock(DesktopWindow.class);
        when(manager.getInitializedWindowsOfClass(PanelSettings.class)).thenReturn(List.of(settings));
        when(manager.getAllInitializedWindows()).thenReturn(List.of(settings));

        fireAllowedRequest(new OpenSettingsRequest(TAB_ID, source));

        verify(source, never()).shutDown();
        verify(manager).showAndMoveToFront(settings);
    }

    @Test
    void whenFireEventAndWindowCreationFailsThenDoNotShowSettings() {
        when(manager.getInitializedWindowsOfClass(PanelSettings.class)).thenReturn(null);
        try (var resources = mockStatic(PluginResource.class);
             var notifications = mockStatic(NotificationUtils.class)) {
            resources.when(() -> PluginResource.loadAvailableSettingTabs(session)).thenReturn(Set.of(tab));

            OpenSettingsEvent.fireEvent(manager, session, new OpenSettingsRequest(TAB_ID));

            verify(manager).showWindow(SettingsConfig.class);
            verify(manager, never()).showAndMoveToFront(settings);
            notifications.verify(() -> NotificationUtils.info("Settings page is unavailable"));
        }
    }

    @Test
    void whenFireEventAndTabSelectionFailsThenDoNotMoveSettingsToFront() {
        when(manager.getInitializedWindowsOfClass(PanelSettings.class)).thenReturn(List.of(settings));
        when(settings.selectTab(TAB_ID)).thenReturn(false);
        try (var resources = mockStatic(PluginResource.class);
             var notifications = mockStatic(NotificationUtils.class)) {
            resources.when(() -> PluginResource.loadAvailableSettingTabs(session)).thenReturn(Set.of(tab));

            OpenSettingsEvent.fireEvent(manager, session, new OpenSettingsRequest(TAB_ID));

            verify(settings).selectTab(TAB_ID);
            verify(manager, never()).showAndMoveToFront(settings);
            notifications.verify(() -> NotificationUtils.info("Settings page is unavailable"));
        }
    }

    private void fireAllowedRequest(OpenSettingsRequest request) {
        try (var resources = mockStatic(PluginResource.class);
             var notifications = mockStatic(NotificationUtils.class)) {
            resources.when(() -> PluginResource.loadAvailableSettingTabs(session)).thenReturn(Set.of(tab));

            OpenSettingsEvent.fireEvent(manager, session, request);

            notifications.verifyNoInteractions();
        }
    }
}
