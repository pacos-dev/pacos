package org.pacos.core.component.plugin.manager.runtime;

import org.pacos.base.security.Permission;
import org.pacos.base.security.PermissionScope;

public record PermissionDefinition(String getKey, String getLabel, String getCategory,
                                   String getDescription, PermissionScope getScope) implements Permission {

    public PermissionDefinition(String key, String label, String category, String description) {
        this(key, label, category, description, PermissionScope.UI);
    }

    public static PermissionDefinition copyOf(Permission permission) {
        return new PermissionDefinition(permission.getKey(), permission.getLabel(),
                permission.getCategory(), permission.getDescription(), permission.getScope());
    }
}
