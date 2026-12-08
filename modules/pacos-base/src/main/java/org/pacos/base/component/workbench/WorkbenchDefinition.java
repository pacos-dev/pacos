package org.pacos.base.component.workbench;

import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Immutable plugin-defined layout policy. List order determines the default rail order.
 * View identities must be unique, permitted positions must belong to the topology, and
 * at most one default view may be active at each position. Unspecified splitter defaults
 * are inherited from the topology.
 *
 * @param key stable preference namespace
 * @param topology supported dock structure
 * @param views ordered view definitions, defensively copied
 * @param splitterDefaults optional overrides for supported splitters, strictly between 0 and 100
 */
public record WorkbenchDefinition(WorkbenchKey key, WorkbenchTopology topology,
                                  List<WorkbenchViewDefinition> views,
                                  Map<WorkbenchSplitter, Double> splitterDefaults) {

    public WorkbenchDefinition {
        Objects.requireNonNull(key, "key");
        Objects.requireNonNull(topology, "topology");
        views = List.copyOf(views);
        Set<String> ids = new HashSet<>();
        Set<WorkbenchPosition> activePositions = new HashSet<>();
        for (WorkbenchViewDefinition view : views) {
            if (!ids.add(view.id())) {
                throw new IllegalArgumentException("Duplicate view id: " + view.id());
            }
            if (!view.allowedPositions().isEmpty()
                    && !topology.positions().containsAll(view.allowedPositions())) {
                throw new IllegalArgumentException("Unsupported docking position: " + view.id());
            }
            if (!topology.positions().contains(view.defaultPosition())) {
                throw new IllegalArgumentException("Unsupported default position: " + view.id());
            }
            if (view.defaultActive() && !activePositions.add(view.defaultPosition())) {
                throw new IllegalArgumentException("Multiple default active views at one position");
            }
        }
        Map<WorkbenchSplitter, Double> defaults = new EnumMap<>(WorkbenchSplitter.class);
        defaults.putAll(topology.defaultSplitters());
        splitterDefaults.forEach((splitter, value) -> {
            if (!defaults.containsKey(splitter)) {
                throw new IllegalArgumentException("Unsupported splitter: " + splitter);
            }
            requireSplitterPosition(value);
            defaults.put(splitter, value);
        });
        splitterDefaults = Map.copyOf(defaults);
    }

    /**
     * Uses all splitter defaults supplied by the topology.
     *
     * @param key stable preference namespace
     * @param topology supported dock structure
     * @param views ordered view definitions
     */
    public WorkbenchDefinition(WorkbenchKey key, WorkbenchTopology topology,
            List<WorkbenchViewDefinition> views) {
        this(key, topology, views, Map.of());
    }

    /** Rejects values that would collapse a visible split or are not finite. */
    static void requireSplitterPosition(double position) {
        if (!Double.isFinite(position) || position <= 0.0 || position >= 100.0) {
            throw new IllegalArgumentException("Splitter position must be between 0 and 100");
        }
    }
}
