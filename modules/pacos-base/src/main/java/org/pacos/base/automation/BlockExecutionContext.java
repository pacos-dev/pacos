package org.pacos.base.automation;

/**
 * Identifies an actual block attempt independently of its variable scope or
 * scenario definition. All identifiers are opaque; each retry has a new attempt ID.
 */
public record BlockExecutionContext(String processInstanceId, String activityExecutionId, String attemptId) {

    public BlockExecutionContext {
        requireIdentity(processInstanceId);
        requireIdentity(activityExecutionId);
        requireIdentity(attemptId);
    }

    private static void requireIdentity(String identity) {
        if (identity == null || identity.isBlank()) {
            throw new IllegalArgumentException("Execution identity must not be blank");
        }
    }
}
