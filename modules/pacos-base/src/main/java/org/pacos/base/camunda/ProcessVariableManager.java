package org.pacos.base.camunda;

/**
 * Provides block results, process variables and transaction-scoped resource compensation.
 * @deprecated Retained for source and binary linkage compatibility only; unsupported by PacOS runtime since 3.8.
 * Use {@link org.pacos.base.automation.ProcessVariableManager}. Scheduled for removal in 4.0.
 */
// Retain the legacy binary/source contract until its scheduled removal in PacOS 4.0.
@SuppressWarnings("java:S1133")
@Deprecated(since = "3.8.0", forRemoval = true)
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
