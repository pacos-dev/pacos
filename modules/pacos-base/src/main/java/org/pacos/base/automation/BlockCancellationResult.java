package org.pacos.base.automation;

/** Outcome of requesting cancellation, never proof of activity termination. */
public enum BlockCancellationResult {

    /** The block does not implement cancellation. */
    UNSUPPORTED,

    /** The request was accepted; execution may still be running. */
    REQUESTED,

    /** The block could not request cancellation of the identified attempt. */
    REJECTED
}
