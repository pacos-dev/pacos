package org.pacos.core.component.plugin.manager.isolation;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.pacos.base.window.DesktopWindow;
import org.pacos.base.window.config.WindowConfig;
import org.pacos.core.component.plugin.manager.runtime.PluginExtensions;

public interface ArtifactLifecycleProbe extends AutoCloseable {

    String inspect() throws Exception;

    String resources();

    PluginExtensions discoverExtensions();

    <T extends WindowConfig> T resolveWindowConfig(Class<T> type);

    DesktopWindow createWindow(WindowConfig config);

    boolean httpConfigured();

    boolean exposesDocumentation(String path);

    boolean dispatch(HttpServletRequest request, HttpServletResponse response) throws Exception;

    void prepareShutdown();

    @Override
    void close();
}
