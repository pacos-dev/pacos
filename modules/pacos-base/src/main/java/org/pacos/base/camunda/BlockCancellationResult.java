package org.pacos.base.camunda;

/**
 * Outcome of requesting cancellation, never proof of activity termination.
 * @deprecated Retained for source and binary linkage compatibility only; unsupported by PacOS runtime since 3.8.
 * Use {@link org.pacos.base.automation.BlockCancellationResult}. Scheduled for removal in 4.0.
 */
@Deprecated(since = "3.8.0", forRemoval = true)
public enum BlockCancellationResult {

    /** The block does not implement cancellation. */
    UNSUPPORTED,

    /** The request was accepted; execution may still be running. */
    REQUESTED,

    /** The block could not request cancellation of the identified attempt. */
    REJECTED
}
