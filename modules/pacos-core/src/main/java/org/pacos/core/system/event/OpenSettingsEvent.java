package org.pacos.core.system.event;

import java.util.List;

import org.pacos.base.event.OpenSettingsRequest;
import org.pacos.base.session.UserSession;
import org.pacos.base.utils.notification.NotificationUtils;
import org.pacos.base.window.DesktopWindow;
import org.pacos.base.window.manager.WindowManager;
import org.pacos.core.component.plugin.manager.PluginResource;
import org.pacos.core.component.settings.view.PanelSettings;
import org.pacos.core.component.settings.view.config.SettingsConfig;

/** Routes settings navigation requests within the current desktop UI. */
public final class OpenSettingsEvent {

    private OpenSettingsEvent() {
    }

    public static void fireEvent(WindowManager manager, UserSession session, OpenSettingsRequest request) {
        if (!new SettingsConfig().isAllowedForCurrentSession(session)
                || PluginResource.loadAvailableSettingTabs(session).stream()
                        .filter(tab -> request.tabId().equals(tab.getId())).count() != 1) {
            NotificationUtils.info("Settings page is unavailable");
            return;
        }

        List<DesktopWindow> windows = manager.getInitializedWindowsOfClass(PanelSettings.class);
        DesktopWindow existing = windows == null || windows.isEmpty() ? null : windows.getFirst();
        if (request.source() != null && request.source() != existing
                && manager.getAllInitializedWindows().contains(request.source())) {
            manager.close(request.source());
        }

        DesktopWindow window = existing == null ? manager.showWindow(SettingsConfig.class) : existing;
        if (!(window instanceof PanelSettings settings) || !settings.selectTab(request.tabId())) {
            NotificationUtils.info("Settings page is unavailable");
            return;
        }
        manager.showAndMoveToFront(settings);
    }
}
