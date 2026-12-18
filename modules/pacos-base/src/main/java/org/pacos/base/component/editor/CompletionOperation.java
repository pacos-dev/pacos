package org.pacos.base.component.editor;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Owns the bridge future and best-effort cancellation handle for one completion request.
 * Source cleanup is thread-safe and independent of Vaadin UI access.
 */
final class CompletionOperation {
    private final CompletableFuture<CompletionResult> result = new CompletableFuture<>();
    private final AtomicReference<CompletableFuture<?>> source = new AtomicReference<>();

    /**
     * Bridges a provider stage without requiring it to expose a cancellable future.
     *
     * @param stage provider completion stage
     */
    CompletionOperation(CompletionStage<CompletionResult> stage) {
        try {
            source.set(stage.toCompletableFuture());
        } catch (UnsupportedOperationException ignored) {
            // Some CompletionStage implementations do not expose a cancellable future.
        }
        var target = result;
        stage.whenComplete((value, error) -> target.complete(error == null ? value : null));
    }

    /**
     * @return bridge future used for timeout and result delivery
     */
    CompletableFuture<CompletionResult> result() {
        return result;
    }

    /**
     * Atomically releases the source handle and attempts to cancel unfinished work.
     * Safe to invoke repeatedly or concurrently.
     */
    void releaseSource() {
        var previous = source.getAndSet(null);
        if (previous != null && !previous.isDone()) {
            previous.cancel(false);
        }
    }

    /**
     * Cancels the bridge before releasing the source to suppress stale delivery.
     */
    void cancel() {
        result.cancel(false);
        releaseSource();
    }
}
