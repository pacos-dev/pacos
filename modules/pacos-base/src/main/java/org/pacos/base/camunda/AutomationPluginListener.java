package org.pacos.base.camunda;

import java.util.UUID;

/**
 * Lifecycle contract for automation consumers. The activation identity is
 * independent of Spring and changes on each installation/start cycle.
 * @deprecated Retained for source and binary linkage compatibility only; unsupported by PacOS runtime since 3.8.
 * Use {@link org.pacos.base.automation.AutomationPluginListener}. Scheduled for removal in 4.0.
 */
// Retain the legacy binary/source contract until its scheduled removal in PacOS 4.0.
@SuppressWarnings("java:S1133")
@Deprecated(since = "3.8.0", forRemoval = true)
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
