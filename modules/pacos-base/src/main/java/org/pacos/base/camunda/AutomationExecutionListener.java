package org.pacos.base.camunda;

/**
 * Plugin SPI for releasing resources owned by an automation execution.
 * Implementations are discovered in the owning plugin's application context.
 * The engine calls them independently of UI sessions and BPMN configuration.
 * Implementations must be idempotent and thread-safe and report cleanup failures.
 * The engine coordinates outstanding work and unregisters implementations before
 * closing their plugin context.
 * @deprecated Retained for source and binary linkage compatibility only; unsupported by PacOS runtime since 3.8.
 * Use {@link org.pacos.base.automation.AutomationExecutionListener}. Scheduled for removal in 4.0.
 */
// Retain the legacy binary/source contract until its scheduled removal in PacOS 4.0.
@SuppressWarnings("java:S1133")
@Deprecated(since = "3.8.0", forRemoval = true)
@FunctionalInterface
public interface AutomationExecutionListener {

    /**
     * Releases resources for a committed terminal process instance, including
     * completion, cancellation and fatal failure resulting in committed deletion.
     *
     * @param processInstanceId actual engine instance identifier, not a business
     *                          key, definition ID or shared variable scope
     */
    void executionTerminated(String processInstanceId);

    /**
     * Compensates an individual external resource registered before creation in
     * an engine transaction that rolled back. Ignore resource types not owned
     * by this implementation; verify both process and unique resource identity.
     * Never compensate other resources created in successful transactions.
     */
    default void resourceRolledBack(String processInstanceId, String resourceType, String resourceId) {
    }
}
