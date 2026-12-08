package org.pacos.base.camunda;

/**
 * Plugin SPI for releasing resources owned by a completed automation execution.
 * Implementations are discovered in the owning plugin's application context.
 * The engine calls them after committed process termination, independently of
 * UI sessions and BPMN block configuration.
 *
 * <p>Implementations must be idempotent and thread-safe, stop only resources
 * belonging to the supplied process instance, and report cleanup failures.
 * The engine must coordinate outstanding delegate work before dispatching and
 * unregister implementations before closing their plugin context.</p>
 */
@FunctionalInterface
public interface AutomationExecutionListener {

    /**
     * Releases resources for a terminal process instance, including normal
     * completion, cancellation and fatal failure resulting in committed deletion.
     *
     * @param processInstanceId actual engine instance identifier, not a business
     *                          key, process definition ID or shared variable scope
     * @throws RuntimeException when cleanup fails and should be retried
     */
    void executionTerminated(String processInstanceId);
}
