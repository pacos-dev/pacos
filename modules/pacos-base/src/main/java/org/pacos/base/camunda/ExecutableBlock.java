package org.pacos.base.camunda;

import java.util.List;
import java.util.Objects;

import org.vaadin.addons.variablefield.data.Scope;

/**
 * @deprecated Retained for source and binary linkage compatibility only; unsupported by PacOS runtime since 3.8.
 * Use {@link org.pacos.base.automation.ExecutableBlock}. Scheduled for removal in 4.0.
 */
// Retain the legacy binary/source contract until its scheduled removal in PacOS 4.0.
@SuppressWarnings("java:S1133")
@Deprecated(since = "3.8.0", forRemoval = true)
public interface ExecutableBlock<T> {

    BlockMetadata basicData();

    BlockFormHandler<T> blockForm();

    /**
     * Executes a block using the legacy invocation contract.
     *
     * @param processVariableManager - variable manager from current execution
     * @param bean            - bean of custom form. Can be null if not specified
     * @param scopes          - variable scope from pacos system for current execution
     */
    void execute(ProcessVariableManager processVariableManager,T bean, List<Scope> scopes) throws Exception;

    /**
     * Executes one identified attempt. Implementations may override this method
     * to associate cancellable resources with the attempt identity.
     * The default preserves existing block implementations.
     */
    // Preserve the checked-exception contract of the existing execute method for legacy plugins.
    @SuppressWarnings("java:S112")
    default void execute(ProcessVariableManager processVariableManager, T bean, List<Scope> scopes,
                         BlockExecutionContext context) throws Exception {
        Objects.requireNonNull(context);
        execute(processVariableManager, bean, scopes);
    }

    /**
     * Requests cancellation of the identified attempt from a separate engine thread.
     * Implementations must be thread-safe, idempotent and return promptly; they
     * must handle a request racing with resource creation or normal completion.
     * Never cancel other attempts of the same block or process.
     *
     * A returned result or thrown exception does not prove that execution has
     * ended. The engine must wait for both execution and this callback to exit
     * before cleanup or plugin unloading. The default does not support cancellation.
     *
     * @throws Exception if the cancellation operation itself fails
     */
    // Cancellation may propagate checked exceptions from different plugin-specific drivers and clients.
    @SuppressWarnings("java:S112")
    default BlockCancellationResult cancel(BlockExecutionContext context) throws Exception {
        Objects.requireNonNull(context);
        return BlockCancellationResult.UNSUPPORTED;
    }

    default void execute(ProcessVariableManager processVariableManager, List<Scope> scopes, String jsonModel) throws Exception {
        execute(processVariableManager, blockForm().readModel(jsonModel).orElse(null), scopes);
    }
}
