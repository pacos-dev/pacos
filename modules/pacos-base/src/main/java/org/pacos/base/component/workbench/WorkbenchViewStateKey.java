package org.pacos.base.component.workbench;

import java.util.Objects;

/** Identifies view preferences independently from dock positions and layout revisions. */
public record WorkbenchViewStateKey(WorkbenchKey workbench, String viewId, String scope) {

    public WorkbenchViewStateKey {
        Objects.requireNonNull(workbench, "workbench");
        viewId = WorkbenchKey.requireIdentifier(viewId, "viewId");
        if (scope != null) {
            scope = WorkbenchKey.requireIdentifier(scope, "scope");
        }
    }
}
