package org.pacos.core.component.plugin.manager.isolation;

import java.util.List;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.pacos.base.component.setting.SettingTab;
import org.pacos.base.window.config.WindowConfig;

public interface ProxyArtifactRuntimeProbe extends AutoCloseable {

    List<WindowConfig> windows();

    List<SettingTab> settings();

    void dispatch(HttpServletRequest request, HttpServletResponse response) throws Exception;

    void seedConfiguration(int listenerPort, int destinationPort) throws Exception;

    void prepareShutdown();

    @Override
    void close();
}
