package org.pacos.base.automation;

import java.util.UUID;

/**
 * Lifecycle contract for automation consumers. Extensions may come from an
 * active plugin or from the platform's main application context. A plugin
 * receives a new owner identity each time it starts. The main context keeps
 * its own identity for the lifetime of the platform.
 */
public interface AutomationPluginListener {

    void pluginInitialized(UUID activationId, AutomationExtensions extensions);

    /**
     * Close admission and drain execution, forms and cleanup owned by this
     * activation. Throw to veto removal. Repeated calls must be safe.
     */
    void prepareForDependencyShutdown(UUID activationId);

    default void pluginRemoved(UUID activationId) {
        prepareForDependencyShutdown(activationId);
    }
}
