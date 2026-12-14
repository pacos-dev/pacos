package org.pacos.core.component.plugin.manager;

import org.pacos.core.component.plugin.manager.data.PluginDataLoader;

public final class UnloadProgressProbe {

    private final PluginUnloadProgress progress;

    public UnloadProgressProbe(PluginDataLoader data) {
        progress = new PluginUnloadProgress(data);
    }

    public void finish(Runnable closeWindows, Runnable prepare, Runnable unregister,
                       Runnable removeDiscovery, Runnable removeDocumentation) {
        progress.finish(closeWindows, prepare, unregister, removeDiscovery, removeDocumentation);
    }
}
