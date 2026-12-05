package org.pacos.common.view.action;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.ArrayList;

import com.vaadin.flow.shared.Registration;

/** Ordered, UI-owned registry of commands and removable change listeners. */
public final class ActionRegistry {

    private final Map<String, ComponentAction> actions = new LinkedHashMap<>();
    private final List<Runnable> listeners = new ArrayList<>();

    /** Adds a uniquely identified command and returns its removal registration. */
    public Registration register(ComponentAction action) {
        Objects.requireNonNull(action, "action");
        if (actions.putIfAbsent(action.id(), action) != null) {
            throw new IllegalArgumentException("Duplicate action: " + action.id());
        }
        refresh();
        return new Registration() {
            private boolean removed;

            @Override
            public void remove() {
                if (removed) {
                    return;
                }
                removed = true;
                if (actions.get(action.id()) == action) {
                    actions.remove(action.id());
                    refresh();
                }
            }
        };
    }

    /** Returns an immutable snapshot in registration order. */
    public List<ComponentAction> actions() {
        return List.copyOf(actions.values());
    }

    /** Executes a registered command, subject to its current policies. */
    public boolean invoke(String id) {
        ComponentAction action = actions.get(id);
        return action != null && action.invoke();
    }

    /** Subscribes to registry or policy changes until the registration is removed. */
    public Registration addChangeListener(Runnable listener) {
        Objects.requireNonNull(listener, "listener");
        Runnable subscription = listener::run;
        listeners.add(subscription);
        return () -> listeners.remove(subscription);
    }

    /** Re-evaluates action presentation after a state or permission change. */
    public void refresh() {
        List.copyOf(listeners).forEach(Runnable::run);
    }
}
