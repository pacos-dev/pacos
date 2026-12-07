package org.pacos.common.view.workbench;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

import com.vaadin.flow.shared.Registration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.pacos.base.component.workbench.WorkbenchEvent;

/** Delivers committed layout events in order, even when a listener triggers another change. */
final class WorkbenchEventPublisher {

    private static final Logger LOG = LoggerFactory.getLogger(WorkbenchEventPublisher.class);

    private final List<Consumer<WorkbenchEvent>> listeners = new ArrayList<>();
    private final Deque<WorkbenchEvent> pending = new ArrayDeque<>();
    private boolean publishing;
    private boolean disposed;

    Registration add(Consumer<WorkbenchEvent> listener) {
        Objects.requireNonNull(listener, "listener");
        Consumer<WorkbenchEvent> subscription = listener::accept;
        listeners.add(subscription);
        return () -> listeners.remove(subscription);
    }

    void publish(WorkbenchEvent event) {
        if (disposed) {
            return;
        }
        pending.addLast(event);
        if (publishing) {
            return;
        }
        publishing = true;
        try {
            while (!pending.isEmpty() && !disposed) {
                WorkbenchEvent next = pending.removeFirst();
                for (Consumer<WorkbenchEvent> listener : List.copyOf(listeners)) {
                    if (disposed) {
                        break;
                    }
                    try {
                        listener.accept(next);
                    } catch (RuntimeException exception) {
                        LOG.warn("Workbench listener failed", exception);
                    }
                }
            }
        } finally {
            publishing = false;
        }
    }

    void dispose() {
        disposed = true;
        listeners.clear();
        pending.clear();
    }
}
