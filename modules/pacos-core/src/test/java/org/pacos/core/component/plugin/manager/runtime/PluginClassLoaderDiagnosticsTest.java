package org.pacos.core.component.plugin.manager.runtime;

import java.lang.ref.Reference;
import java.lang.ref.ReferenceQueue;
import java.lang.ref.WeakReference;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.pacos.base.diagnostics.PluginClassLoaderState;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.fail;

class PluginClassLoaderDiagnosticsTest {
    @Test
    void whenCallOpenedAndClosedThenTrackIndependentActivations() {
        var diagnostics = new PluginClassLoaderDiagnostics();
        var first = new ClassLoader() {};
        var second = new ClassLoader() {};
        long firstId = diagnostics.opened(first, "plugin", "1", "ISOLATED_V2");
        long secondId = diagnostics.opened(second, "plugin", "1", "ISOLATED_V2");
        assertNotEquals(firstId, secondId);
        diagnostics.closed(firstId);
        assertEquals(PluginClassLoaderState.AWAITING_GC, diagnostics.snapshot().getFirst().state());
        assertEquals(PluginClassLoaderState.ACTIVE, diagnostics.snapshot().getLast().state());
        Reference.reachabilityFence(first);
        Reference.reachabilityFence(second);
    }

    @Test
    void whenCallSnapshotAfterCollectionThenReportCollected() throws InterruptedException {
        var diagnostics = new PluginClassLoaderDiagnostics();
        var queue = new ReferenceQueue<ClassLoader>();
        var reference = openAndClose(diagnostics, queue);
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (System.nanoTime() < deadline) {
            System.gc();
            if (reference.refersTo(null) && diagnostics.snapshot().getFirst().state()
                    == PluginClassLoaderState.COLLECTED) {
                return;
            }
            queue.remove(50);
        }
        fail("Classloader was not collected within the diagnostic test deadline");
    }

    private WeakReference<ClassLoader> openAndClose(
            PluginClassLoaderDiagnostics diagnostics, ReferenceQueue<ClassLoader> queue) {
        var loader = new ClassLoader() {};
        long id = diagnostics.opened(loader, "plugin", "1", "ISOLATED_V2");
        diagnostics.closed(id);
        return new WeakReference<>(loader, queue);
    }

    @Test
    void whenCallSnapshotWithExcessHistoryThenRetainActiveAndBoundHistoricalEntries() {
        var diagnostics = new PluginClassLoaderDiagnostics();
        var loader = new ClassLoader() {};
        long active = diagnostics.opened(loader, "active", "1", "ISOLATED_V2");
        for (int i = 0; i < 160; i++) {
            diagnostics.closed(diagnostics.opened(loader, "plugin", "1", "ISOLATED_V2"));
        }
        assertEquals(151, diagnostics.snapshot().size());
        assertEquals(active, diagnostics.snapshot().getFirst().id());
        assertEquals(10, diagnostics.discardedHistory());
        Reference.reachabilityFence(loader);
    }
}
