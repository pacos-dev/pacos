package org.pacos.base.component.workbench;

import java.util.Map;
import java.util.Set;

import static org.pacos.base.component.workbench.WorkbenchPosition.LEFT_BOTTOM;
import static org.pacos.base.component.workbench.WorkbenchPosition.LEFT_CENTER;
import static org.pacos.base.component.workbench.WorkbenchPosition.LEFT_TOP;
import static org.pacos.base.component.workbench.WorkbenchPosition.RIGHT_BOTTOM;
import static org.pacos.base.component.workbench.WorkbenchPosition.RIGHT_CENTER;
import static org.pacos.base.component.workbench.WorkbenchPosition.RIGHT_TOP;
import static org.pacos.base.component.workbench.WorkbenchSplitter.BOTTOM_DOCK;
import static org.pacos.base.component.workbench.WorkbenchSplitter.BOTTOM_HORIZONTAL;
import static org.pacos.base.component.workbench.WorkbenchSplitter.LEFT_DOCK;
import static org.pacos.base.component.workbench.WorkbenchSplitter.LEFT_VERTICAL;
import static org.pacos.base.component.workbench.WorkbenchSplitter.MAIN_HORIZONTAL;
import static org.pacos.base.component.workbench.WorkbenchSplitter.RIGHT_DOCK;
import static org.pacos.base.component.workbench.WorkbenchSplitter.RIGHT_VERTICAL;

/**
 * Supported layout structures. STANDARD provides four dock positions and three splitters;
 * EXTENDED provides six dock positions, six splitters and a non-dockable center.
 * The middle rail regions are available only in EXTENDED.
 */
public enum WorkbenchTopology {
    STANDARD(Set.of(LEFT_TOP, LEFT_BOTTOM, RIGHT_TOP, RIGHT_BOTTOM),
            Map.of(MAIN_HORIZONTAL, 30.0, LEFT_VERTICAL, 50.0, RIGHT_VERTICAL, 50.0), false),
    EXTENDED(Set.of(LEFT_TOP, LEFT_CENTER, LEFT_BOTTOM, RIGHT_TOP, RIGHT_CENTER, RIGHT_BOTTOM),
            Map.of(LEFT_DOCK, 20.0, RIGHT_DOCK, 80.0, BOTTOM_DOCK, 80.0,
                    LEFT_VERTICAL, 50.0, RIGHT_VERTICAL, 50.0, BOTTOM_HORIZONTAL, 50.0), true);

    private final Set<WorkbenchPosition> positions;
    private final Map<WorkbenchSplitter, Double> defaultSplitters;
    private final boolean fixedCenter;

    WorkbenchTopology(Set<WorkbenchPosition> positions,
            Map<WorkbenchSplitter, Double> defaultSplitters, boolean fixedCenter) {
        this.positions = Set.copyOf(positions);
        this.defaultSplitters = Map.copyOf(defaultSplitters);
        this.fixedCenter = fixedCenter;
    }

    /** @return immutable set of supported docking regions */
    public Set<WorkbenchPosition> positions() {
        return positions;
    }

    /** @return immutable map of native splitter defaults, expressed in percent */
    public Map<WorkbenchSplitter, Double> defaultSplitters() {
        return defaultSplitters;
    }

    /** @return whether the topology requires a separate non-dockable center component */
    public boolean hasFixedCenter() {
        return fixedCenter;
    }
}
