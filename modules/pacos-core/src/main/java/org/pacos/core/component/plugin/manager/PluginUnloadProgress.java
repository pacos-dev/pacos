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
    private final PluginShutdownTimeout shutdown = new PluginShutdownTimeout();
    private Phase phase = Phase.CLOSE_WINDOWS;

    PluginUnloadProgress(PluginDataLoader data) {
        this.data = data;
    }

    PluginDataLoader data() {
        return data;
    }

    void finish(Runnable closeWindows, Runnable prepare, Runnable unregister, Runnable removeDiscovery,
                Runnable removeDocumentation) {
        while (phase != Phase.COMPLETE) {
            switch (phase) {
                case CLOSE_WINDOWS -> {
                    shutdown.run("plugin window shutdown", closeWindows);
                    phase = Phase.PREPARE;
                }
                case PREPARE -> {
                    shutdown.run("plugin shutdown preparation", prepare);
                    phase = Phase.UNREGISTER_EXTENSIONS;
                }
                case UNREGISTER_EXTENSIONS -> {
                    shutdown.run("plugin extension unregister", unregister);
                    phase = Phase.REMOVE_DISCOVERY;
                }
                case REMOVE_DISCOVERY -> {
                    shutdown.run("plugin discovery removal", removeDiscovery);
                    phase = Phase.CLOSE_RUNTIME;
                }
                case CLOSE_RUNTIME -> {
                    shutdown.run("plugin context close", data::close);
                    phase = Phase.REMOVE_DOCUMENTATION;
                }
                case REMOVE_DOCUMENTATION -> {
                    shutdown.run("plugin API documentation removal", removeDocumentation);
                    phase = Phase.COMPLETE;
                }
                case COMPLETE -> throw new IllegalStateException("Unload already complete");
            }
        }
    }

    private enum Phase {
        CLOSE_WINDOWS, PREPARE, UNREGISTER_EXTENSIONS, REMOVE_DISCOVERY, CLOSE_RUNTIME, REMOVE_DOCUMENTATION, COMPLETE
    }
}
