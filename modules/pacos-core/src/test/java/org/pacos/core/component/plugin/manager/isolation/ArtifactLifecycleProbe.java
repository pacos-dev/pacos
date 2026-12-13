package org.pacos.core.component.plugin.manager.isolation;

import org.pacos.base.window.DesktopWindow;
import org.pacos.base.window.config.WindowConfig;
import org.pacos.core.component.plugin.manager.runtime.PluginExtensions;

public interface ArtifactLifecycleProbe extends AutoCloseable {

    String inspect() throws Exception;

    String resources();

    PluginExtensions discoverExtensions();

    <T extends WindowConfig> T resolveWindowConfig(Class<T> type);

    DesktopWindow createWindow(WindowConfig config);

    void prepareShutdown();

    @Override
    void close();
}
