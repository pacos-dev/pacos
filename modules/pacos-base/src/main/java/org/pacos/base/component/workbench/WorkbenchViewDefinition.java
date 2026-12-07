package org.pacos.base.component.workbench;

import java.util.Objects;
import java.util.Set;

/**
 * Plugin-owned identity and docking policy for one view, independent of its live component.
 * The default position must be included among the allowed positions.
 *
 * @param id stable identifier matching exactly one presentation factory
 * @param defaultPosition position used on first opening or when an old position is no longer allowed
 * @param allowedPositions permitted docking regions, defensively copied
 * @param defaultActive whether the view is initially visible in the default layout
 */
public record WorkbenchViewDefinition(String id, WorkbenchPosition defaultPosition,
                                      Set<WorkbenchPosition> allowedPositions, boolean defaultActive) {

    public WorkbenchViewDefinition {
        id = WorkbenchKey.requireIdentifier(id, "view id");
        Objects.requireNonNull(defaultPosition, "defaultPosition");
        allowedPositions = Set.copyOf(allowedPositions);
        if (!allowedPositions.contains(defaultPosition)) {
            throw new IllegalArgumentException("The default position must be allowed");
        }
    }
}
