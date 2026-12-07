package org.pacos.base.component.workbench;

import java.util.Objects;

/** Identifies an independent layout namespace; the platform resolves user ownership separately. */
public record WorkbenchKey(String pluginId, String workbenchId, String workspaceId) {

    public WorkbenchKey {
        pluginId = requireIdentifier(pluginId, "pluginId");
        workbenchId = requireIdentifier(workbenchId, "workbenchId");
        if (workspaceId != null) {
            workspaceId = requireIdentifier(workspaceId, "workspaceId");
        }
    }

    public WorkbenchKey(String pluginId, String workbenchId) {
        this(pluginId, workbenchId, null);
    }

    static String requireIdentifier(String value, String name) {
        Objects.requireNonNull(value, name);
        if (value.isBlank() || !value.equals(value.strip())) {
            throw new IllegalArgumentException(name + " must be a nonblank stable identifier");
        }
        return value;
    }
}
