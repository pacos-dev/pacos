package org.pacos.base.automation;

/** Provides attempt input, staged block results and external resource compensation. */
public interface ProcessVariableManager {

    Object getVariable(String name);

    /**
     * Stages a result for publication after successful execution. The engine
     * prefixes the result with the configured block alias. Values must be
     * portable across plugin classloaders; do not return live resources or
     * plugin-specific objects. The engine defines supported value types and limits.
     *
     * @param name variable name
     * @param value portable variable value
     */
    void setVariable(String name, Object value);

    /**
     * Registers an external resource for compensation if the current attempt
     * does not commit. Register before creating the resource. Use a globally
     * unique resource identity and a plugin-specific resource type; both are
     * scalar metadata and are never published as result variables.
     * A successful attempt discards the registration.
     *
     * @throws UnsupportedOperationException if the engine cannot guarantee
     * compensation notification; the caller must not create the resource in that case
     */
    default void registerRollbackResource(String resourceType, String resourceId) {
        throw new UnsupportedOperationException("Automation rollback compensation is not supported");
    }
}
