package org.pacos.core.component.plugin.manager.runtime;

import java.lang.ref.ReferenceQueue;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.pacos.base.diagnostics.ClassLoaderDiagnostics;
import org.pacos.base.diagnostics.PluginClassLoaderEntry;
import org.pacos.base.diagnostics.PluginClassLoaderState;

// One host-owned registry is required to correlate classloader activations across plugin runtimes.
@SuppressWarnings("java:S6548")
public final class PluginClassLoaderDiagnostics implements ClassLoaderDiagnostics {

    private static final PluginClassLoaderDiagnostics INSTANCE = new PluginClassLoaderDiagnostics();
    private static final int HISTORY_LIMIT = 150;
    private long discardedHistory;
    private final ReferenceQueue<ClassLoader> queue = new ReferenceQueue<>();
    private final Map<Long, TrackedClassLoader> tracked = new LinkedHashMap<>();
    private long sequence;

    PluginClassLoaderDiagnostics() {
    }

    public static PluginClassLoaderDiagnostics getInstance() {
        return INSTANCE;
    }

    public synchronized long opened(ClassLoader loader, String artifact, String version, String format) {
        drain();
        long id = ++sequence;
        tracked.put(id, new TrackedClassLoader(loader, queue,
                new PluginClassLoaderEntry(id, artifact, version, format, PluginClassLoaderState.ACTIVE, System.currentTimeMillis(), 0)));
        return id;
    }

    public synchronized void closed(long id) {
        drain();
        var reference = tracked.get(id);
        if (reference != null && reference.entry().state() == PluginClassLoaderState.ACTIVE) {
            reference.update(PluginClassLoaderState.AWAITING_GC, System.currentTimeMillis());
        }
    }

    @Override
    public synchronized List<PluginClassLoaderEntry> snapshot() {
        drain();
        return tracked.values().stream().map(TrackedClassLoader::entry).toList();
    }

    public synchronized long discardedHistory() {
        drain();
        return discardedHistory;
    }

    private void drain() {
        TrackedClassLoader reference;
        while ((reference = (TrackedClassLoader) queue.poll()) != null) {
            reference.update(PluginClassLoaderState.COLLECTED, reference.entry().closedAt());
        }
        var historical = new ArrayList<Long>();
        tracked.forEach((id, item) -> {
            if (item.entry().state() != PluginClassLoaderState.ACTIVE) {
                historical.add(id);
            }
        });
        for (int i = 0; i < historical.size() - HISTORY_LIMIT; i++) {
            tracked.remove(historical.get(i));
            discardedHistory++;
        }
    }

}
