package org.pacos.core.component.plugin.manager;

import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

import org.pacos.core.component.plugin.dto.PluginDTO;
import org.pacos.core.component.plugin.service.PluginService;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Maintains the plugin catalog and exposes a facade for runtime operations.
 */
@Component
public class PluginManager {

    private final PluginService pluginService;
    private final PluginState pluginState;
    private final PluginLifecycle pluginLifecycle;

    public PluginManager(PluginService pluginService, PluginState pluginState, PluginLifecycle pluginLifecycle) {
        this.pluginService = pluginService;
        this.pluginState = pluginState;
        this.pluginLifecycle = pluginLifecycle;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void initializePluginsOnApplicationReadyEvent() {
        pluginLifecycle.initializeResources();
        pluginService.findNotRemovedPlugin().forEach(this::addPlugin);
        // Preserve startup readiness without filling the bounded lifecycle executor queue.
        pluginService.findEnabledPlugin().forEach(plugin -> startPlugin(plugin).join());
    }

    /**
     * Adds plugin metadata during startup and after installation without starting it.
     */
    public void addPlugin(PluginDTO plugin) {
        pluginState.addPlugin(plugin);
    }

    /**
     * Removes plugin resources and its catalog entry during update or uninstall.
     */
    public void removePlugin(PluginDTO plugin) {
        pluginLifecycle.removePlugin(plugin, () -> pluginState.removePlugin(plugin));
    }

    /**
     * Executes a multi-step artifact operation on the existing lifecycle worker.
     * The scoped synchronous operations cannot be used after the callback or
     * from a different thread/artifact. Never enqueue and join another lifecycle
     * task from the callback.
     */
    public CompletableFuture<Void> executeArtifactOperation(PluginDTO artifact,
            Consumer<ArtifactOperations> action) {
        return pluginLifecycle.executeArtifactOperation(artifact, () -> {
            var operations = new ScopedArtifactOperations(artifact);
            try {
                action.accept(operations);
            } finally {
                operations.closed = true;
            }
        });
    }

    /** Stops and deletes one exact installed version without releasing the artifact reservation. */
    public CompletableFuture<Void> uninstallPlugin(PluginDTO plugin) {
        return executeArtifactOperation(plugin, operations -> {
            if (!operations.stop(plugin)) {
                throw new IllegalStateException("Plugin could not be stopped: " + plugin);
            }
            pluginLifecycle.removePlugin(plugin, () -> {
                pluginService.removePluginVersion(plugin);
                pluginState.removePlugin(plugin);
            });
        });
    }

    /** Restricted runtime operations within a single artifact mutation. */
    public interface ArtifactOperations {

        boolean start(PluginDTO plugin);

        boolean stop(PluginDTO plugin);

        void remove(PluginDTO plugin);
    }

    private final class ScopedArtifactOperations implements ArtifactOperations {
        private final String groupId;
        private final String artifactName;
        private final Thread owner = Thread.currentThread();
        private boolean closed;

        private ScopedArtifactOperations(PluginDTO artifact) {
            groupId = artifact.getGroupId();
            artifactName = artifact.getArtifactName();
        }

        private void requireScope(PluginDTO plugin) {
            if (Thread.currentThread() != owner || closed
                    || !groupId.equals(plugin.getGroupId()) || !artifactName.equals(plugin.getArtifactName())) {
                throw new IllegalStateException("Operation is outside its artifact lifecycle reservation");
            }
        }

        @Override
        public boolean start(PluginDTO plugin) {
            requireScope(plugin);
            return pluginLifecycle.startInOperation(plugin);
        }

        @Override
        public boolean stop(PluginDTO plugin) {
            requireScope(plugin);
            return pluginLifecycle.stopInOperation(plugin);
        }

        @Override
        public void remove(PluginDTO plugin) {
            requireScope(plugin);
            removePlugin(plugin);
        }
    }

    public CompletableFuture<Boolean> stopPlugin(PluginDTO plugin) {
        return pluginLifecycle.stopPlugin(plugin);
    }

    public CompletableFuture<Boolean> startPlugin(PluginDTO plugin) {
        return pluginLifecycle.startPlugin(plugin);
    }
}
