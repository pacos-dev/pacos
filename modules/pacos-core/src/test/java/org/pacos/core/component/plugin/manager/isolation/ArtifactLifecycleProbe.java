package org.pacos.core.component.plugin.manager.isolation;

import org.pacos.core.component.plugin.manager.runtime.PluginExtensions;

public interface ArtifactLifecycleProbe extends AutoCloseable {

    String inspect() throws Exception;

    String resources();

    PluginExtensions discoverExtensions();

    void prepareShutdown();

    @Override
    void close();
}
