package org.pacos.core.component.plugin.manager;

import org.pacos.core.component.plugin.manager.data.PluginDataLoader;
import org.pacos.core.component.plugin.manager.data.PluginShutdownTimeout;

/**
 * Monotonic teardown cursor retained until every destructive phase succeeds.
 * Access is serialized by the owning artifact lifecycle lock. A retry never
 * invokes a completed phase or discovers beans in an already closed context.
 */
final class PluginUnloadProgress {

    private final PluginDataLoader data;
    private Phase phase = Phase.UNREGISTER_EXTENSIONS;

    PluginUnloadProgress(PluginDataLoader data) {
        this.data = data;
    }

    PluginDataLoader data() {
        return data;
    }

    void finish(Runnable unregister, Runnable removeDiscovery, Runnable removeDocumentation) {
        while (phase != Phase.COMPLETE) {
            switch (phase) {
                case UNREGISTER_EXTENSIONS -> {
                    PluginShutdownTimeout.run("plugin extension unregister", unregister);
                    phase = Phase.REMOVE_DISCOVERY;
                }
                case REMOVE_DISCOVERY -> {
                    PluginShutdownTimeout.run("plugin discovery removal", removeDiscovery);
                    phase = Phase.CLOSE_RUNTIME;
                }
                case CLOSE_RUNTIME -> {
                    PluginShutdownTimeout.run("plugin context close", data::close);
                    phase = Phase.REMOVE_DOCUMENTATION;
                }
                case REMOVE_DOCUMENTATION -> {
                    PluginShutdownTimeout.run("plugin API documentation removal", removeDocumentation);
                    phase = Phase.COMPLETE;
                }
                case COMPLETE -> throw new IllegalStateException("Unload already complete");
            }
        }
    }

    private enum Phase {
        UNREGISTER_EXTENSIONS, REMOVE_DISCOVERY, CLOSE_RUNTIME, REMOVE_DOCUMENTATION, COMPLETE
    }
}
