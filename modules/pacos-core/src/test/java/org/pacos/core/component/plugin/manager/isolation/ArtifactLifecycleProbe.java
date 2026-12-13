package org.pacos.core.component.plugin.manager.isolation;

public interface ArtifactLifecycleProbe extends AutoCloseable {

    String inspect() throws Exception;

    String resources();

    void prepareShutdown();

    @Override
    void close();
}
