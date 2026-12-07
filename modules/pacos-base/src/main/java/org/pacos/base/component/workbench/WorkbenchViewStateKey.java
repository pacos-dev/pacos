package org.pacos.base.component.workbench;

import java.util.Objects;

/**
 * Identifies view preferences independently from dock positions and layout revisions.
 * Scope must remain stable for the lifetime of a materialized view.
 *
 * @param workbench owning layout namespace
 * @param viewId stable registered view identity
 * @param scope optional context-specific preference identity, or null for shared preferences
 */
public record WorkbenchViewStateKey(WorkbenchKey workbench, String viewId, String scope) {

    public WorkbenchViewStateKey {
        Objects.requireNonNull(workbench, "workbench");
        viewId = WorkbenchKey.requireIdentifier(viewId, "viewId");
        if (scope != null) {
            scope = WorkbenchKey.requireIdentifier(scope, "scope");
        }
    }
}
