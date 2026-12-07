package org.pacos.common.view.workbench;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;
import java.util.stream.Collectors;

import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.shared.Registration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.pacos.base.component.workbench.WorkbenchDefinition;
import org.pacos.base.component.workbench.WorkbenchEvent;
import org.pacos.base.component.workbench.WorkbenchPosition;
import org.pacos.base.component.workbench.WorkbenchSplitter;
import org.pacos.base.component.workbench.WorkbenchState;
import org.pacos.base.component.workbench.WorkbenchStateStore;
import org.pacos.base.component.workbench.WorkbenchView;
import org.pacos.base.component.workbench.WorkbenchViewDefinition;

/**
 * Window-owned workbench with independent plugin-defined views and layout preferences.
 * Invoke operations under the owning UI lock. Hiding or moving a view does not close
 * its documents or release domain resources. The consumer owns definitive domain cleanup.
 */
public final class PacosWorkbench<C> extends Div {

    private static final Logger LOG = LoggerFactory.getLogger(PacosWorkbench.class);

    private final WorkbenchLayoutModel model;
    private final Map<String, WorkbenchView<C>> views = new LinkedHashMap<>();
    private final Map<String, Component> instances = new LinkedHashMap<>();
    private final List<Consumer<WorkbenchEvent>> listeners = new ArrayList<>();
    private final WorkbenchMenu menu;
    private final WorkbenchContentLayout content;
    private WorkbenchState state;
    private C context;
    private boolean disposed;
    private WorkbenchPreferenceBinding preferences;
    private WorkbenchViewPreferences viewPreferences;

    public PacosWorkbench(WorkbenchDefinition definition, List<WorkbenchView<C>> views) {
        this(definition, views, null, null, null);
    }

    /**
     * Creates a workbench using reconciled preferences and optional fixed center content.
     * Extended layouts require a center; standard layouts do not accept one.
     */
    public PacosWorkbench(WorkbenchDefinition definition, List<WorkbenchView<C>> registrations,
            WorkbenchState savedState, Component center, C initialContext) {
        this(definition, registrations, savedState, center, initialContext, null);
    }

    private PacosWorkbench(WorkbenchDefinition definition, List<WorkbenchView<C>> registrations,
            WorkbenchState savedState, Component center, C initialContext,
            WorkbenchViewPreferences viewPreferences) {
        this.viewPreferences = viewPreferences;
        Objects.requireNonNull(definition, "definition");
        model = new WorkbenchLayoutModel(definition);
        for (WorkbenchView<C> view : registrations) {
            if (views.putIfAbsent(view.id(), view) != null) {
                throw new IllegalArgumentException("Duplicate view registration: " + view.id());
            }
        }
        Set<String> expected = definition.views().stream()
                .map(WorkbenchViewDefinition::id).collect(Collectors.toSet());
        if (!expected.equals(views.keySet())) {
            throw new IllegalArgumentException("Registrations must match the layout definition");
        }
        if (definition.topology().hasFixedCenter() != (center != null)) {
            throw new IllegalArgumentException("Center content must match the topology");
        }
        context = initialContext;
        state = model.restore(savedState);
        menu = new WorkbenchMenu(definition, views, state, this::toggleView,
                move -> moveView(move.id(), move.destination(), move.index()));
        content = new WorkbenchContentLayout(definition.topology(), center, this::resize);
        HorizontalLayout shell = new HorizontalLayout(menu.leftRail(), content, menu.rightRail());
        shell.setSizeFull();
        shell.setPadding(false);
        shell.setSpacing(false);
        shell.setFlexGrow(1, content);
        shell.addClassName("pacos-workbench-shell");
        setSizeFull();
        addClassName("pacos-workbench");
        add(shell);
        render(state, context, instances);
    }

    /**
     * Creates a workbench with platform-managed preferences. The store resolves the
     * authenticated user; the plugin provides only the layout namespace.
     */
    public static <C> PacosWorkbench<C> persisted(WorkbenchDefinition definition,
            List<WorkbenchView<C>> views, WorkbenchStateStore store, Component center, C initialContext) {
        WorkbenchPreferenceBinding binding = new WorkbenchPreferenceBinding(definition.key(), store);
        PacosWorkbench<C> workbench = new PacosWorkbench<>(definition, views,
                binding.load(), center, initialContext,
                new WorkbenchViewPreferences(definition.key(), store));
        workbench.preferences = binding;
        return workbench;
    }

    public WorkbenchState state() {
        return state;
    }

    /** Registers a window-local listener for completed layout transitions. */
    public Registration addWorkbenchListener(Consumer<WorkbenchEvent> listener) {
        requireOpen();
        listeners.add(Objects.requireNonNull(listener));
        return () -> listeners.remove(listener);
    }

    public void activateView(String id) {
        requireOpen();
        apply(model.activate(state, id), WorkbenchEvent.Kind.ACTIVATED, id, null);
    }

    public void hideView(String id) {
        requireOpen();
        apply(model.close(state, id), WorkbenchEvent.Kind.HIDDEN, id, null);
    }

    public void toggleView(String id) {
        requireOpen();
        WorkbenchState next = model.toggle(state, id);
        WorkbenchEvent.Kind kind = next.activeViews().containsValue(id)
                ? WorkbenchEvent.Kind.ACTIVATED : WorkbenchEvent.Kind.HIDDEN;
        apply(next, kind, id, null);
    }

    public void moveView(String id, WorkbenchPosition destination, int finalIndex) {
        requireOpen();
        apply(model.move(state, id, destination, finalIndex), WorkbenchEvent.Kind.MOVED, id, null);
    }

    public void resize(WorkbenchSplitter splitter, double position) {
        requireOpen();
        apply(model.resize(state, splitter, position), WorkbenchEvent.Kind.RESIZED, null, splitter);
    }

    public void resetLayout() {
        requireOpen();
        WorkbenchState defaults = model.reset();
        if (state.equals(defaults) && preferences != null) {
            preferences.reset();
            return;
        }
        apply(defaults, WorkbenchEvent.Kind.RESET, null, null);
    }

    /**
     * Registers a fixed rail action after the given dock group. Actions remain in
     * registration order and are not views, drag targets or persisted preferences.
     * The returned registration removes only this action.
     */
    public Registration addRailAction(WorkbenchPosition position, Component action) {
        requireOpen();
        return menu.addRailAction(Objects.requireNonNull(position), Objects.requireNonNull(action));
    }

    /** Explicit checkpoint for an instantiated view, without changing layout preferences. */
    public void saveViewState(String id) {
        requireOpen();
        if (!views.containsKey(id)) {
            throw new IllegalArgumentException("Unknown view: " + id);
        }
        if (viewPreferences != null) {
            viewPreferences.save(instances.get(id));
        }
    }

    /**
     * Changes the context of document-dependent views without changing layout preferences.
     * Workspace views retain their component instances; the plugin may reuse its document views.
     */
    public void setContext(C nextContext) {
        requireOpen();
        if (Objects.equals(context, nextContext)) {
            return;
        }
        Map<String, Component> retained = new LinkedHashMap<>(instances);
        views.values().stream().filter(WorkbenchView::contextDependent).forEach(view -> {
            Component previous = retained.remove(view.id());
            if (viewPreferences != null) {
                viewPreferences.save(previous);
            }
        });
        try {
            render(state, nextContext, retained);
        } catch (RuntimeException exception) {
            if (viewPreferences != null) {
                viewPreferences.retain(instances.values());
            }
            throw exception;
        }
        if (viewPreferences != null) {
            viewPreferences.retain(retained.values());
        }
        instances.clear();
        instances.putAll(retained);
        context = nextContext;
    }

    private void apply(WorkbenchState next, WorkbenchEvent.Kind kind, String id,
            WorkbenchSplitter splitter) {
        if (state.equals(next)) {
            return;
        }
        WorkbenchState previous = state;
        Map<String, Component> resolved = new LinkedHashMap<>(instances);
        if (viewPreferences != null) {
            previous.activeViews().values().stream()
                    .filter(viewId -> !next.activeViews().containsValue(viewId))
                    .forEach(viewId -> viewPreferences.save(instances.get(viewId)));
        }
        try {
            render(next, context, resolved);
        } catch (RuntimeException exception) {
            if (viewPreferences != null) {
                viewPreferences.retain(instances.values());
            }
            throw exception;
        }
        instances.clear();
        instances.putAll(resolved);
        state = next;
        menu.render(state);
        WorkbenchEvent event = new WorkbenchEvent(kind, id, splitter, previous, state);
        if (preferences != null) {
            preferences.changed(event);
        }
        for (Consumer<WorkbenchEvent> listener : List.copyOf(listeners)) {
            try {
                listener.accept(event);
            } catch (RuntimeException exception) {
                LOG.warn("Workbench listener failed", exception);
            }
        }
    }

    private void render(WorkbenchState next, C currentContext, Map<String, Component> resolved) {
        Map<WorkbenchPosition, Component> visible = new EnumMap<>(WorkbenchPosition.class);
        Set<Component> unique = Collections.newSetFromMap(new IdentityHashMap<>());
        next.activeViews().forEach((position, id) -> {
            Component component = resolved.computeIfAbsent(id,
                    key -> createView(key, currentContext));
            if (!unique.add(component)) {
                throw new IllegalArgumentException("Two visible views cannot share one component");
            }
            visible.put(position, component);
        });
        content.render(next, visible);
    }

    private Component createView(String id, C currentContext) {
        Component component = Objects.requireNonNull(views.get(id).content().apply(currentContext), "view content");
        if (viewPreferences != null) {
            viewPreferences.restore(id, component);
        }
        return component;
    }

    /**
     * Releases window-local listeners and content references on definitive window teardown.
     * Temporary detach, minimize and panel hiding must not invoke disposal.
     */
    public void dispose() {
        if (disposed) {
            return;
        }
        disposed = true;
        if (viewPreferences != null) {
            instances.values().forEach(viewPreferences::save);
            viewPreferences.clear();
            viewPreferences = null;
        }
        listeners.clear();
        content.clear();
        menu.clear();
        instances.clear();
        views.clear();
        context = null;
        preferences = null;
        removeAll();
    }

    private void requireOpen() {
        if (disposed) {
            throw new IllegalStateException("Workbench is disposed");
        }
    }
}
