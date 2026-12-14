package org.pacos.base.automation;

import java.util.UUID;

/**
 * Lifecycle contract for automation consumers. The activation identity is
 * independent of Spring and changes on each installation/start cycle.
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
