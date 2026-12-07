package org.pacos.base.component.workbench;

import java.util.EnumMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/** Persistable layout preferences. Does not contain components, documents or domain data. */
public record WorkbenchState(Map<String, WorkbenchPosition> positions,
                             Map<String, Integer> orders,
                             Map<WorkbenchPosition, String> activeViews,
                             Map<WorkbenchSplitter, Double> splitters) {

    public WorkbenchState {
        positions = Map.copyOf(positions);
        orders = Map.copyOf(orders);
        activeViews = Map.copyOf(activeViews);
        splitters = Map.copyOf(splitters);
        if (!positions.keySet().equals(orders.keySet())) {
            throw new IllegalArgumentException("Every placed view must have an order");
        }
        validateOrders(positions, orders);
        for (Map.Entry<WorkbenchPosition, String> active : activeViews.entrySet()) {
            if (positions.get(active.getValue()) != active.getKey()) {
                throw new IllegalArgumentException("Active view is not placed in its active region");
            }
        }
        splitters.values().forEach(WorkbenchDefinition::requireSplitterPosition);
    }

    /** Builds a new state from a plugin's defaults, including its initial visible views. */
    public static WorkbenchState defaults(WorkbenchDefinition definition) {
        Objects.requireNonNull(definition, "definition");
        Map<String, WorkbenchPosition> positions = new LinkedHashMap<>();
        Map<String, Integer> orders = new LinkedHashMap<>();
        Map<WorkbenchPosition, Integer> nextOrder = new EnumMap<>(WorkbenchPosition.class);
        Map<WorkbenchPosition, String> activeViews = new EnumMap<>(WorkbenchPosition.class);
        for (WorkbenchViewDefinition view : definition.views()) {
            WorkbenchPosition position = view.defaultPosition();
            positions.put(view.id(), position);
            orders.put(view.id(), nextOrder.getOrDefault(position, 0));
            nextOrder.merge(position, 1, Integer::sum);
            if (view.defaultActive()) {
                activeViews.put(position, view.id());
            }
        }
        return new WorkbenchState(positions, orders, activeViews, definition.splitterDefaults());
    }

    private static void validateOrders(Map<String, WorkbenchPosition> positions,
            Map<String, Integer> orders) {
        Map<WorkbenchPosition, Set<Integer>> used = new EnumMap<>(WorkbenchPosition.class);
        orders.forEach((id, order) -> {
            WorkbenchKey.requireIdentifier(id, "view id");
            if (order < 0 || !used.computeIfAbsent(positions.get(id), ignored -> new HashSet<>()).add(order)) {
                throw new IllegalArgumentException("Orders must be nonnegative and unique per position");
            }
        });
    }
}
