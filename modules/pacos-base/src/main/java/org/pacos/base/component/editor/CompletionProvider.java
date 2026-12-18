package org.pacos.base.component.editor;

import java.util.concurrent.CompletionStage;

/**
 * Component-scoped completion source. Implementations must return promptly and
 * must not access Vaadin UI state from background threads.
 */
@FunctionalInterface
public interface CompletionProvider {
    CompletionStage<CompletionResult> complete(CompletionRequest request);
}
