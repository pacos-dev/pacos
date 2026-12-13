package org.pacos.core.component.plugin.manager.isolation;

public interface ArtifactLifecycleProbe extends AutoCloseable {

    String inspect() throws Exception;

    void prepareShutdown();

    @Override
    void close();
}
