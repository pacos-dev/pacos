package org.pacos.base.listener;

import org.springframework.context.ApplicationContext;

/**
 * Optional synchronous pre-unload SPI for a plugin or core subsystem that uses
 * extensions from another plugin. It complements PluginShutdownPreparation,
 * which releases the target plugin's own resources. PluginListener remains
 * a best-effort notification contract, not an unload veto.
 */
@FunctionalInterface
public interface PluginDependencyShutdownPreparation {

    /**
     * Close admission to the target's extensions and release references and
     * admitted work before the target context can be closed. Ignore targets
     * that this component does not use. Throw on failure to veto unload.
     * Implementations must be idempotent and retryable; partial success is
     * not undone. Do not retain the target context after successful completion
     * or enqueue and wait for another platform lifecycle operation. Called
     * on a shutdown worker outside UI session locks, before target-owned preparation.
     * A coordinator wait timeout does not cancel the action.
     */
    void prepareForDependencyShutdown(ApplicationContext targetContext);
}
