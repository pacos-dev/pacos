package org.pacos.base.camunda;

/**
 * Identifies an actual block attempt independently of its variable scope or
 * BPMN definition. All identifiers are opaque; each retry has a new attempt ID.
 * @deprecated Retained for source and binary linkage compatibility only; unsupported by PacOS runtime since 3.8.
 * Use {@link org.pacos.base.automation.BlockExecutionContext}. Scheduled for removal in 4.0.
 */
// Retain the legacy binary/source contract until its scheduled removal in PacOS 4.0.
@SuppressWarnings({"java:S1133", "java:S5738"})
@Deprecated(since = "3.8.0", forRemoval = true)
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
