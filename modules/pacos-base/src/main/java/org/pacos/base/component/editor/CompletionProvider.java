package org.pacos.base.component.editor;

import java.util.concurrent.CompletionStage;

/**
 * Component-scoped completion source. Implementations must return promptly and
 * must not access Vaadin UI state from background threads.
 */
@FunctionalInterface
public interface CompletionProvider {
    /**
     * Computes completion candidates for the supplied document snapshot.
     * Implementations should offload expensive work and support cancellation where possible.
     * The editor may discard stale results or fall back to static suggestions after a timeout.
     *
     * @param request immutable editor snapshot
     * @return non-null stage yielding a completion result or null for static fallback
     */
    CompletionStage<CompletionResult> complete(CompletionRequest request);
}
