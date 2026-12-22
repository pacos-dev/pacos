package org.pacos.core.component.plugin.manager.runtime;

import java.lang.ref.ReferenceQueue;
import java.lang.ref.WeakReference;

import org.pacos.base.diagnostics.PluginClassLoaderEntry;
import org.pacos.base.diagnostics.PluginClassLoaderState;

final class TrackedClassLoader extends WeakReference<ClassLoader> {
    private PluginClassLoaderEntry entry;

    TrackedClassLoader(ClassLoader loader, ReferenceQueue<ClassLoader> queue, PluginClassLoaderEntry entry) {
        super(loader, queue);
        this.entry = entry;
    }

    PluginClassLoaderEntry entry() {
        return entry;
    }

    void update(PluginClassLoaderState state, long closedAt) {
        entry = new PluginClassLoaderEntry(entry.id(), entry.artifact(), entry.version(), entry.format(),
                state, entry.openedAt(), closedAt);
    }
}
