package org.pacos.common.view.workbench;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import org.pacos.base.component.workbench.WorkbenchDefinition;
import org.pacos.base.component.workbench.WorkbenchPosition;
import org.pacos.base.component.workbench.WorkbenchSplitter;
import org.pacos.base.component.workbench.WorkbenchState;
import org.pacos.base.component.workbench.WorkbenchViewDefinition;

/**
 * Pure layout operations for both built-in workbench topologies.
 * UI rendering and persistence are deliberately separate from this model.
 */
public final class WorkbenchLayoutModel {

    private final WorkbenchDefinition definition;
    private final Map<String, WorkbenchViewDefinition> views;
    private final Set<WorkbenchPosition> topologyPositions;

    /**
     * Creates a pure transition model for the supplied layout definition.
     *
     * @param definition immutable current plugin layout policy
     */
    public WorkbenchLayoutModel(WorkbenchDefinition definition) {
        this.definition = Objects.requireNonNull(definition, "definition");
        topologyPositions = definition.topology().positions();
        Map<String, WorkbenchViewDefinition> byId = new LinkedHashMap<>();
        definition.views().forEach(view -> byId.put(view.id(), view));
        views = Map.copyOf(byId);
    }

    /**
     * Reconciles saved preferences with the current plugin definition.
     * Unknown views and splitters are dropped, orders normalized, invalid placements
     * reset, and previously visible views prioritized over newly introduced defaults.
     *
     * @param saved previous preferences, or null for first opening
     * @return reconciled immutable state
     */
    public WorkbenchState restore(WorkbenchState saved) {
        if (saved == null) {
            return WorkbenchState.defaults(definition);
        }
        Map<String, WorkbenchPosition> positions = new LinkedHashMap<>();
        Map<String, Integer> orders = new LinkedHashMap<>();
        restorePlacements(saved, positions, orders);
        return new WorkbenchState(positions, orders, restoreActiveViews(saved, positions),
                restoreSplitters(saved));
    }

    /** Keeps supported splitter values and uses current defaults for newly added splits. */
    private Map<WorkbenchSplitter, Double> restoreSplitters(WorkbenchState saved) {
        Map<WorkbenchSplitter, Double> splitters = new EnumMap<>(WorkbenchSplitter.class);
        splitters.putAll(definition.splitterDefaults());
        saved.splitters().forEach((splitter, value) -> {
            if (splitters.containsKey(splitter)) {
                splitters.put(splitter, value);
            }
        });
        return splitters;
    }

    /** Retains allowed placements in saved order, then appends missing views at their defaults. */
    private void restorePlacements(WorkbenchState saved, Map<String, WorkbenchPosition> positions,
            Map<String, Integer> orders) {
        for (WorkbenchPosition position : definition.topology().positions()) {
            List<String> retained = orderedAt(saved, position).stream()
                    .filter(id -> views.containsKey(id)
                            && allowedPositions(views.get(id)).contains(position))
                    .toList();
            for (String id : retained) {
                positions.put(id, position);
                orders.put(id, ordersAt(positions, position) - 1);
            }
        }
        for (WorkbenchViewDefinition view : definition.views()) {
            if (!positions.containsKey(view.id())) {
                WorkbenchPosition position = view.defaultPosition();
                positions.put(view.id(), position);
                orders.put(view.id(), ordersAt(positions, position) - 1);
            }
        }
    }

    /** Preserves existing visibility choices before considering newly introduced defaults. */
    private Map<WorkbenchPosition, String> restoreActiveViews(WorkbenchState saved,
            Map<String, WorkbenchPosition> positions) {
        Map<WorkbenchPosition, String> active = new EnumMap<>(WorkbenchPosition.class);
        saved.activeViews().forEach((position, id) -> {
            if (positions.get(id) == position) {
                active.put(position, id);
            }
        });
        // Previously visible views take priority over defaults introduced by an update.
        for (WorkbenchViewDefinition view : definition.views()) {
            if (saved.activeViews().containsValue(view.id())) {
                active.putIfAbsent(positions.get(view.id()), view.id());
            }
        }
        for (WorkbenchViewDefinition view : definition.views()) {
            if (!saved.positions().containsKey(view.id()) && view.defaultActive()) {
                active.putIfAbsent(positions.get(view.id()), view.id());
            }
        }
        return active;
    }

    /**
     * Activates a registered view, replacing the visible view in the same region.
     *
     * @param state current reconciled state
     * @param id registered view identifier
     * @return next state, or original instance when unchanged
     */
    public WorkbenchState activate(WorkbenchState state, String id) {
        WorkbenchPosition position = positionOf(state, id);
        if (id.equals(state.activeViews().get(position))) {
            return state;
        }
        Map<WorkbenchPosition, String> active = activeCopy(state);
        active.put(position, id);
        return new WorkbenchState(state.positions(), state.orders(), active, state.splitters());
    }

    /**
     * Hides a view without changing its placement or ordering.
     *
     * @param state current reconciled state
     * @param id registered view identifier
     * @return next state, or original instance when already hidden
     */
    public WorkbenchState close(WorkbenchState state, String id) {
        WorkbenchPosition position = positionOf(state, id);
        if (!id.equals(state.activeViews().get(position))) {
            return state;
        }
        Map<WorkbenchPosition, String> active = activeCopy(state);
        active.remove(position);
        return new WorkbenchState(state.positions(), state.orders(), active, state.splitters());
    }

    /**
     * Switches the visibility of the selected view.
     *
     * @param state current reconciled state
     * @param id registered view identifier
     * @return resulting layout state
     */
    public WorkbenchState toggle(WorkbenchState state, String id) {
        WorkbenchPosition position = positionOf(state, id);
        return id.equals(state.activeViews().get(position)) ? close(state, id) : activate(state, id);
    }

    /**
     * Moves a registered view to a final zero-based index in the destination region.
     * The index is evaluated after removing the moved view from its source.
     * Moving a visible view makes it visible at the destination.
     *
     * @param state current reconciled state
     * @param id registered view identifier
     * @param destination allowed destination
     * @param index final zero-based index; values beyond the end append
     * @return next state, or original instance when unchanged
     */
    public WorkbenchState move(WorkbenchState state, String id, WorkbenchPosition destination, int index) {
        WorkbenchPosition source = positionOf(state, id);
        if (!allowedPositions(views.get(id)).contains(destination) || index < 0) {
            throw new IllegalArgumentException("Invalid destination or order");
        }
        Map<String, WorkbenchPosition> positions = new LinkedHashMap<>(state.positions());
        Map<String, Integer> orders = new LinkedHashMap<>(state.orders());
        List<String> sourceOrder = orderedAt(state, source);
        sourceOrder.remove(id);
        List<String> destinationOrder = source == destination ? sourceOrder : orderedAt(state, destination);
        destinationOrder.add(Math.min(index, destinationOrder.size()), id);
        positions.put(id, destination);
        updateOrders(orders, sourceOrder);
        if (source != destination) {
            updateOrders(orders, destinationOrder);
        }
        Map<WorkbenchPosition, String> active = activeCopy(state);
        if (source != destination && id.equals(active.get(source))) {
            active.remove(source);
            active.put(destination, id);
        }
        WorkbenchState next = new WorkbenchState(positions, orders, active, state.splitters());
        return state.equals(next) ? state : next;
    }

    /**
     * Updates a splitter supported by the selected topology.
     *
     * @param state current reconciled state
     * @param splitter supported native splitter
     * @param value finite percentage strictly between 0 and 100
     * @return next state, or original instance when unchanged
     */
    public WorkbenchState resize(WorkbenchState state, WorkbenchSplitter splitter, double value) {
        if (!definition.splitterDefaults().containsKey(splitter)) {
            throw new IllegalArgumentException("Unsupported splitter: " + splitter);
        }
        if (Double.valueOf(value).equals(state.splitters().get(splitter))) {
            return state;
        }
        Map<WorkbenchSplitter, Double> splitters = new EnumMap<>(WorkbenchSplitter.class);
        splitters.putAll(state.splitters());
        splitters.put(splitter, value);
        return new WorkbenchState(state.positions(), state.orders(), state.activeViews(), splitters);
    }

    /**
     * Restores the plugin defaults rather than the previous saved layout.
     *
     * @return immutable default layout
     */
    public WorkbenchState reset() {
        return WorkbenchState.defaults(definition);
    }

    private WorkbenchPosition positionOf(WorkbenchState state, String id) {
        WorkbenchPosition position = state.positions().get(id);
        if (!views.containsKey(id) || position == null) {
            throw new IllegalArgumentException("Unknown view: " + id);
        }
        return position;
    }

    private Set<WorkbenchPosition> allowedPositions(WorkbenchViewDefinition view) {
        return view.allowedPositions().isEmpty() ? topologyPositions : view.allowedPositions();
    }

    private static int ordersAt(Map<String, WorkbenchPosition> positions, WorkbenchPosition position) {
        return (int) positions.values().stream().filter(position::equals).count();
    }

    private static List<String> orderedAt(WorkbenchState state, WorkbenchPosition position) {
        List<String> ids = new ArrayList<>();
        state.positions().forEach((id, placed) -> {
            if (placed == position) {
                ids.add(id);
            }
        });
        ids.sort(Comparator.comparingInt(state.orders()::get));
        return ids;
    }

    private static Map<WorkbenchPosition, String> activeCopy(WorkbenchState state) {
        Map<WorkbenchPosition, String> active = new EnumMap<>(WorkbenchPosition.class);
        active.putAll(state.activeViews());
        return active;
    }

    private static void updateOrders(Map<String, Integer> orders, List<String> ids) {
        for (int index = 0; index < ids.size(); index++) {
            orders.put(ids.get(index), index);
        }
    }
}
