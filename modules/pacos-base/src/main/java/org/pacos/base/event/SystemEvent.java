package org.pacos.base.event;

import com.vaadin.flow.component.Component;

/**
 * Provides synchronous event communication for platform and plugin systems.
 * Listener registration and removal are thread-safe. Each notification invokes a snapshot
 * of listeners synchronously on the calling thread, in registration order. Exceptions
 * from individual listeners are logged without preventing delivery to subsequent listeners.
 * Concurrent notifications may invoke the same listener simultaneously. Listeners are
 * responsible for synchronizing their own state and acquiring the Vaadin session lock
 * for UI changes. Removing a listener does not cancel callbacks in an already captured snapshot.
 * Event types must not be null; event payloads may be null.
 *
 * @param <T> event type
 */
public class SystemEvent<T extends EventType> {

    private final EventPublisher<T> publisher;

    protected SystemEvent() {
        this.publisher = new EventPublisher<>();
    }

    /**
     * Registers the supplied event's notifier immediately. The caller must unregister it manually.
     *
     * @param event event containing the non-null event type and notifier
     * @throws NullPointerException if the event or its type is null
     */
    public void subscribe(Event<T> event) {
        publisher.subscribe(event.eventType(), event.notifier());
    }

    /**
     * Removes one matching registration for the supplied event.
     *
     * @param event event containing the non-null event type and notifier
     * @throws NullPointerException if the event or its type is null
     */
    public void unsubscribe(Event<T> event) {
        publisher.unsubscribe(event.eventType(), event.notifier());
    }

    /**
     * Registers a notifier immediately. Repeated registrations are retained independently.
     *
     * @param eventType non-null event type
     * @param notifier listener to register
     * @throws NullPointerException if the event type is null
     */
    public void subscribe(T eventType, Notifier notifier) {
        publisher.subscribe(eventType, notifier);
    }

    /**
     * Removes one matching registration. A previously captured notification snapshot is unaffected.
     *
     * @param eventType non-null event type
     * @param notifier listener to remove
     * @throws NullPointerException if the event type is null
     */
    public void unsubscribe(T eventType, Notifier notifier) {
        publisher.unsubscribe(eventType, notifier);
    }

    /**
     * Registers a listener when the component attaches and unregisters it when it detaches.
     * Configure this once per component subscription before attachment, under the owning
     * UI's lifecycle rules. A callback already included in a notification snapshot may
     * still run after detachment.
     *
     * @param c component owning the subscription
     * @param eventType non-null event type
     * @param notifier listener to invoke
     * @throws UnsupportedOperationException if the component is already attached
     */
    public void subscribeOnAttached(Component c, T eventType, Notifier notifier) {
        if (c.isAttached()) {
            throw new UnsupportedOperationException("Component is already attached");
        }
        c.addAttachListener(e -> subscribe(eventType, notifier));
        c.addDetachListener(e -> unsubscribe(eventType, notifier));
    }

    /**
     * Publishes an event synchronously on the calling thread.
     *
     * @param eventType non-null event type
     * @param o event payload, possibly null
     * @throws NullPointerException if the event type is null
     */
    public void notify(T eventType, Object o) {
        publisher.notify(eventType, o);
    }

    /**
     * Publishes an event synchronously with a null payload.
     *
     * @param eventType non-null event type
     * @throws NullPointerException if the event type is null
     */
    public void notify(T eventType) {
        publisher.notify(eventType);
    }
}
