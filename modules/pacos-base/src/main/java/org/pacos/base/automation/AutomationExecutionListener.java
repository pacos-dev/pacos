package org.pacos.base.automation;

/**
 * Plugin SPI for releasing resources owned by an automation execution.
 * Implementations are discovered in the owning plugin's application context.
 * The engine invokes them independently of UI sessions and scenario definitions.
 * Implementations must be idempotent and thread-safe and report cleanup failures.
 * The engine coordinates outstanding work and unregisters implementations before
 * closing their plugin context.
 */
@FunctionalInterface
public interface AutomationExecutionListener {

    /**
     * Releases resources for a terminal execution, including completion,
     * cancellation and fatal failure. The engine must drain active attempts and
     * cancellation callbacks before invoking this method.
     *
     * @param processInstanceId actual execution instance identifier, not a business
     *                          key, definition ID or shared variable scope
     */
    void executionTerminated(String processInstanceId);

    /**
     * Compensates an individual external resource registered before creation
     * in an attempt that did not commit. Ignore resource types not owned by
     * this implementation; verify both execution and unique resource identity.
     * Never compensate resources from successful attempts. Failed callbacks may
     * be retried by the engine.
     */
    default void resourceRolledBack(String processInstanceId, String resourceType, String resourceId) {
    }
}
