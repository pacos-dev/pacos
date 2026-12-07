package org.pacos.base.component.workbench;

import java.util.Objects;

/**
 * Identifies an independent layout namespace; the platform resolves user ownership separately.
 * All supplied identifiers must be nonblank, stable and free of surrounding whitespace.
 * Persisted identifiers are limited to 255 characters by the platform store.
 *
 * @param pluginId owning runtime plugin name
 * @param workbenchId stable workbench identifier within the plugin
 * @param workspaceId stable workspace identifier, or null for a shared workspace layout
 */
public record WorkbenchKey(String pluginId, String workbenchId, String workspaceId) {

    public WorkbenchKey {
        pluginId = requireIdentifier(pluginId, "pluginId");
        workbenchId = requireIdentifier(workbenchId, "workbenchId");
        if (workspaceId != null) {
            workspaceId = requireIdentifier(workspaceId, "workspaceId");
        }
    }

    /**
     * Identifies a workbench without a separate workspace preference scope.
     *
     * @param pluginId owning runtime plugin name
     * @param workbenchId stable workbench identifier
     */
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
