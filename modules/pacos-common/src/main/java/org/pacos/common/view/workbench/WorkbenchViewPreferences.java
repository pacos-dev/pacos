package org.pacos.common.view.workbench;

import java.util.Collection;
import java.util.ConcurrentModificationException;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Objects;

import com.vaadin.flow.component.Component;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.type.TypeFactory;

import org.pacos.base.component.workbench.WorkbenchKey;
import org.pacos.base.component.workbench.WorkbenchStateStore;
import org.pacos.base.component.workbench.WorkbenchViewState;
import org.pacos.base.component.workbench.WorkbenchViewStateKey;
import org.pacos.base.component.workbench.WorkbenchViewStateSnapshot;

/**
 * Window-local bridge for optional view preferences. Plugin classes are decoded
 * using a window-owned mapper, never a global mapper retained by the host.
 */
final class WorkbenchViewPreferences {

    private static final Logger LOG = LoggerFactory.getLogger(WorkbenchViewPreferences.class);

    private final WorkbenchKey key;
    private final WorkbenchStateStore store;
    private final Map<Component, Entry> entries = new IdentityHashMap<>();
    private final ObjectMapper mapper = JsonMapper.builder()
            .typeFactory(TypeFactory.createDefaultInstance()).build();

    WorkbenchViewPreferences(WorkbenchKey key, WorkbenchStateStore store) {
        this.key = Objects.requireNonNull(key, "key");
        this.store = Objects.requireNonNull(store, "store");
    }

    /** Restores once per materialized component, before it is attached to a dock. */
    void restore(String id, Component component) {
        if (!(component instanceof WorkbenchViewState<?> view) || entries.containsKey(component)) {
            return;
        }
        try {
            WorkbenchViewStateKey viewKey = new WorkbenchViewStateKey(key, id, view.stateScope());
            Entry entry = new Entry(viewKey);
            entries.put(component, entry);
            WorkbenchViewStateSnapshot snapshot = store.loadView(viewKey).orElse(null);
            entry.loaded = true;
            if (snapshot != null) {
                entry.revision = snapshot.revision();
                if (snapshot.version() == view.stateVersion()) {
                    restoreTyped(view, snapshot.json());
                    entry.lastJson = snapshot.json();
                    entry.lastVersion = snapshot.version();
                }
            }
        } catch (RuntimeException exception) {
            Entry entry = entries.get(component);
            if (entry != null) {
                entry.suspended = true;
            }
            LOG.warn("Could not restore workbench view preferences for {}", id, exception);
        }
    }

    private <S> void restoreTyped(WorkbenchViewState<S> view, String json) {
        S state = mapper.readValue(json, view.stateType());
        if (state != null) {
            view.restoreState(state);
        }
    }

    /** Captures only instantiated, opted-in views. Unchanged payloads do not issue writes. */
    void save(Component component) {
        Entry entry = entries.get(component);
        if (entry == null || entry.suspended || !(component instanceof WorkbenchViewState<?> view)) {
            return;
        }
        try {
            if (!Objects.equals(entry.key.scope(), view.stateScope())) {
                throw new IllegalStateException("View preference scope changed for a retained component");
            }
            Object state = view.captureState();
            if (state == null) {
                return;
            }
            String json = mapper.writeValueAsString(state);
            int version = view.stateVersion();
            if (version == entry.lastVersion && json.equals(entry.lastJson)) {
                return;
            }
            entry.revision = store.saveView(entry.key, version, json, entry.revision);
            entry.lastJson = json;
            entry.lastVersion = version;
        } catch (ConcurrentModificationException exception) {
            entry.suspended = true;
            LOG.info("Workbench view preferences changed in another window: {}", entry.key);
        } catch (RuntimeException exception) {
            LOG.warn("Could not save workbench view preferences for {}", entry.key, exception);
        }
    }

    /**
     * Explicitly restores plugin-defined defaults and removes only this view's stored state.
     * A failed decode is recoverable if its revision was loaded successfully.
     */
    boolean reset(Component component) {
        Entry entry = entries.get(component);
        if (entry == null || !entry.loaded || !(component instanceof WorkbenchViewState<?> view)) {
            return false;
        }
        try {
            if (!Objects.equals(entry.key.scope(), view.stateScope())) {
                return false;
            }
            return resetTyped(view, entry);
        } catch (ConcurrentModificationException exception) {
            entry.suspended = true;
            LOG.info("Workbench view preferences changed in another window: {}", entry.key);
        } catch (RuntimeException exception) {
            entry.suspended = true;
            LOG.warn("Could not reset workbench view preferences for {}", entry.key, exception);
        }
        return false;
    }

    private <S> boolean resetTyped(WorkbenchViewState<S> view, Entry entry) {
        S defaults = view.defaultState();
        if (defaults == null) {
            return false;
        }
        String defaultJson = mapper.writeValueAsString(defaults);
        int version = view.stateVersion();
        store.resetView(entry.key, entry.revision);
        entry.revision = null;
        entry.suspended = true;
        view.restoreState(defaults);
        entry.lastVersion = version;
        entry.lastJson = defaultJson;
        entry.suspended = false;
        return true;
    }

    /** Releases obsolete context instances without retaining plugin component references. */
    void retain(Collection<Component> components) {
        entries.keySet().removeIf(component -> components.stream().noneMatch(current -> current == component));
    }

    void clear() {
        entries.clear();
    }

    private static final class Entry {

        private final WorkbenchViewStateKey key;
        private String revision;
        private String lastJson;
        private int lastVersion;
        private boolean suspended;
        private boolean loaded;

        private Entry(WorkbenchViewStateKey key) {
            this.key = key;
        }
    }
}
