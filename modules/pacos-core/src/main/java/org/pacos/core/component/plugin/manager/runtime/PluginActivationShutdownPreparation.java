package org.pacos.core.component.plugin.manager.runtime;

/**
 * Internal dependency veto for consumers tracking an activation by identity.
 * Implementations must be idempotent and retryable.
 */
@FunctionalInterface
public interface PluginActivationShutdownPreparation {

    void prepareForDependencyShutdown(PluginActivation target);
}
