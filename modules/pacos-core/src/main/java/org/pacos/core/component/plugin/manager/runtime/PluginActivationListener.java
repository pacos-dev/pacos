package org.pacos.core.component.plugin.manager.runtime;

import java.util.Set;

/**
 * Internal platform notification; retaining its arguments cannot retain plugin classes.
 */
public interface PluginActivationListener {

    void initialized(PluginActivation activation, Set<PermissionDefinition> permissions);

    default void removed(PluginActivation activation) {
    }
}
