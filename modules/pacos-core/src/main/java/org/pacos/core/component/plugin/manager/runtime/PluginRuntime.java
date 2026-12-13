package org.pacos.core.component.plugin.manager.runtime;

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

    void prepareForShutdown();

    void close();
}
