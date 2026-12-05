package org.pacos.base.event;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Provides synchronous event broadcasting using thread-safe listener snapshots.
 */
public class EventPublisher<T extends EventType> {

    private static final Logger LOG = LoggerFactory.getLogger(EventPublisher.class);

    private final Map<T, CopyOnWriteArrayList<Notifier>> notifiers = new ConcurrentHashMap<>();

    EventPublisher() {
    }

    void subscribe(T eventType, Notifier notifier) {
        notifiers.computeIfAbsent(eventType, e -> new CopyOnWriteArrayList<>()).add(notifier);
    }

    void unsubscribe(T eventType, Notifier notifier) {
        var listeners = notifiers.get(eventType);
        if (listeners != null) {
            listeners.remove(notifier);
        }
    }

    void notify(T eventType, Object o) {
        var listeners = notifiers.get(eventType);
        if (listeners == null) {
            LOG.debug("Listener for event not found {}", eventType);
            return;
        }

        for (Notifier listener : listeners) {
            try {
                listener.notify(o);
            } catch (Exception ex) {
                LOG.error("Error during notification for event type: {}", eventType, ex);
            }
        }
    }

    void notify(T eventType) {
        this.notify(eventType, null);
    }

}
