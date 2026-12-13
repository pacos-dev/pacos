package org.pacos.core.component.plugin.manager.runtime;

import org.pacos.base.security.Permission;

public record PermissionDefinition(String getKey, String getLabel, String getCategory,
                                   String getDescription) implements Permission {

    public static PermissionDefinition copyOf(Permission permission) {
        return new PermissionDefinition(permission.getKey(), permission.getLabel(),
                permission.getCategory(), permission.getDescription());
    }
}
