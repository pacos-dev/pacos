package org.pacos.base.camunda;

/** Provides block results, process variables and transaction-scoped resource compensation. */
public interface ProcessVariableManager {

    Object getVariable(String name);

    /**
     * The alias from the block configuration prefixes the result variable name.
     * @param name variable name
     * @param value serializable variable value
     */
    void setVariable(String name, Object value);

    /**
     * Registers an external resource for compensation if the current engine
     * transaction rolls back. Register before creating the resource. Use a
     * globally unique resource identity and a plugin-specific resource type;
     * both are scalar metadata and are never persisted as process variables.
     * A successful commit discards the registration.
     *
     * @throws UnsupportedOperationException if the adapter cannot guarantee
     * rollback notification; the caller must not create the resource in that case
     */
    default void registerRollbackResource(String resourceType, String resourceId) {
        throw new UnsupportedOperationException("Automation rollback compensation is not supported");
    }
}
