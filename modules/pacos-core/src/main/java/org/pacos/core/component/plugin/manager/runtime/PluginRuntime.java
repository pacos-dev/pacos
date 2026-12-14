package org.pacos.core.component.plugin.manager.runtime;

import java.util.List;
import java.util.Map;
import java.util.Set;

import org.pacos.base.automation.AutomationExtensions;
import org.pacos.base.automation.AutomationPluginListener;
import org.pacos.base.window.DesktopWindow;
import org.pacos.base.window.config.WindowConfig;

/**
 * Internal lifecycle boundary for one plugin activation. A failed operation
 * retains ownership so the lifecycle coordinator can retry.
 */
public interface PluginRuntime {

    PluginExtensions discoverExtensions();

    <T extends WindowConfig> T resolveWindowConfig(Class<T> type);

    DesktopWindow createWindow(WindowConfig config);

    PluginHttpEndpoint httpEndpoint();

    default Set<PermissionDefinition> discoverPermissions() {
        return Set.of();
    }

    default Set<PluginActivationListener> activationListeners() {
        return Set.of();
    }

    default Map<String, PluginActivationShutdownPreparation> dependencyPreparations() {
        return Map.of();
    }

    default AutomationExtensions discoverAutomationExtensions() {
        return new AutomationExtensions(List.of(), List.of());
    }

    default Set<AutomationPluginListener> automationListeners() {
        return Set.of();
    }

    void prepareForShutdown();

    void close();
}
