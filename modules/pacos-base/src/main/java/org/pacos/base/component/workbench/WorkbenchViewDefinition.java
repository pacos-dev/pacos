package org.pacos.base.component.workbench;

import java.util.Objects;
import java.util.Set;

/** Plugin-owned identity and docking policy for one view, independent of its live component. */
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
