package org.pacos.common.view.workbench;

import java.util.Collection;
import java.util.Collections;
import java.util.EnumMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.stream.Collectors;

import com.vaadin.flow.component.Component;

import org.pacos.base.component.workbench.WorkbenchDefinition;
import org.pacos.base.component.workbench.WorkbenchPosition;
import org.pacos.base.component.workbench.WorkbenchState;
import org.pacos.base.component.workbench.WorkbenchView;
import org.pacos.base.component.workbench.WorkbenchViewDefinition;

/**
 * Window-local registry of plugin view factories and materialized instances.
 * Resolves candidate content before changing the displayed layout, validates ownership
 * and coordinates optional presentation preferences independently of layout persistence.
 */
final class WorkbenchViewRegistry<C> {

    private final Map<String, WorkbenchView<C>> views = new LinkedHashMap<>();
    private final Map<String, Component> instances = new LinkedHashMap<>();
    private final BooleanSupplier active;
    private WorkbenchViewPreferences preferences;
    private Component fixedCenter;
    private C context;

    WorkbenchViewRegistry(WorkbenchDefinition definition, List<WorkbenchView<C>> registrations,
            Component center, C context, WorkbenchViewPreferences preferences, BooleanSupplier active) {
        this.preferences = preferences;
        this.active = Objects.requireNonNull(active, "active");
        this.context = context;
        this.fixedCenter = center;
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
        if (center != null && center.getParent().isPresent()) {
            throw new IllegalArgumentException("Center content already belongs to a component");
        }
    }

    Map<String, WorkbenchView<C>> registrations() {
        return Collections.unmodifiableMap(views);
    }

    boolean hasContext(C next) {
        return Objects.equals(context, next);
    }

    /** Resolves visible components without losing hidden instances or stealing external content. */
    void render(WorkbenchState state, WorkbenchContentLayout layout) {
        render(state, context, new LinkedHashMap<>(instances), layout);
    }

    /** Captures only views leaving the visible layout; a move retains the same instance. */
    void checkpointHidden(WorkbenchState previous, WorkbenchState next) {
        if (preferences != null) {
            previous.activeViews().values().stream()
                    .filter(id -> !next.activeViews().containsValue(id))
                    .forEach(id -> preferences.save(instances.get(id)));
        }
    }

    void changeContext(WorkbenchState state, C next, WorkbenchContentLayout layout) {
        Map<String, Component> retained = new LinkedHashMap<>(instances);
        views.values().stream().filter(WorkbenchView::contextDependent).forEach(view -> {
            Component previous = retained.remove(view.id());
            if (preferences != null) {
                preferences.save(previous);
            }
        });
        if (active.getAsBoolean()) {
            render(state, next, retained, layout);
            context = next;
        }
    }

    private void render(WorkbenchState state, C currentContext, Map<String, Component> candidate,
            WorkbenchContentLayout layout) {
        Map<WorkbenchPosition, Component> visible = new EnumMap<>(WorkbenchPosition.class);
        try {
            for (var entry : state.activeViews().entrySet()) {
                if (!active.getAsBoolean()) {
                    return;
                }
                Component component = candidate.computeIfAbsent(entry.getValue(),
                        key -> create(key, currentContext, candidate.values()));
                visible.put(entry.getKey(), component);
            }
            if (!active.getAsBoolean()) {
                return;
            }
            validateUnique(candidate.values());
            if (preferences != null) {
                candidate.forEach(preferences::restore);
            }
            if (!active.getAsBoolean()) {
                return;
            }
            layout.render(state, visible, active);
        } catch (RuntimeException exception) {
            if (preferences != null) {
                preferences.retain(instances.values());
            }
            throw exception;
        }
        if (!active.getAsBoolean()) {
            return;
        }
        instances.clear();
        instances.putAll(candidate);
        if (preferences != null) {
            preferences.retain(instances.values());
        }
    }

    private Component create(String id, C currentContext, Collection<Component> candidate) {
        Component component = Objects.requireNonNull(views.get(id).content().apply(currentContext), "view content");
        if (component == fixedCenter || candidate.stream().anyMatch(existing -> existing == component)
                || instances.entrySet().stream().anyMatch(entry -> !entry.getKey().equals(id)
                        && entry.getValue() == component)) {
            throw new IllegalArgumentException("A component cannot be registered as two workbench views");
        }
        if (component.getParent().isPresent() && instances.get(id) != component) {
            throw new IllegalArgumentException("View content already belongs to another component");
        }
        return component;
    }

    private void validateUnique(Collection<Component> components) {
        Set<Component> unique = Collections.newSetFromMap(new IdentityHashMap<>());
        for (Component component : components) {
            if (component == fixedCenter || !unique.add(component)) {
                throw new IllegalArgumentException("A component cannot be registered as two workbench views");
            }
        }
    }

    boolean owns(Component component) {
        return component == fixedCenter || instances.values().stream().anyMatch(existing -> existing == component);
    }

    void checkpoint(String id) {
        if (!views.containsKey(id)) {
            throw new IllegalArgumentException("Unknown view: " + id);
        }
        if (preferences != null) {
            preferences.save(instances.get(id));
        }
    }

    boolean resetPreferences(String id) {
        if (!views.containsKey(id)) {
            throw new IllegalArgumentException("Unknown view: " + id);
        }
        return preferences != null && preferences.reset(instances.get(id));
    }

    /** Captures materialized views before clearing all plugin-owned references. */
    void dispose(boolean capture) {
        try {
            if (preferences != null && capture) {
                instances.values().forEach(preferences::save);
            }
        } finally {
            if (preferences != null) {
                preferences.clear();
                preferences = null;
            }
            instances.clear();
            views.clear();
            fixedCenter = null;
            context = null;
        }
    }
}
