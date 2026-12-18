package org.pacos.base.component.editor;

import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.UIDetachedException;
import java.lang.ref.WeakReference;
import java.util.concurrent.CancellationException;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Coordinates component-scoped completion requests under the Vaadin session lock.
 * Enforces request limits, invalidates superseded generations and delivers only current
 * results through UI access. Background callbacks hold weak editor and UI references.
 */
final class CompletionCoordinator {
    private static final Logger LOGGER = LoggerFactory.getLogger(CompletionCoordinator.class);
    private static final long MIN_REQUEST_INTERVAL_NANOS = TimeUnit.MILLISECONDS.toNanos(50);
    private static final int MAX_DOCUMENT_LENGTH = 262144;
    private static final int MAX_COMPLETION_ITEMS = 100;
    private static final int MAX_REQUEST_ID_LENGTH = 32;
    private static final int COMPLETION_TIMEOUT_SECONDS = 2;

    private final LongSupplier nanoTime;
    private CompletionProvider completionProvider;
    private CompletionOperation pendingOperation;
    private long completionGeneration;
    private long lastRequestNanos;

    CompletionCoordinator() {
        this(System::nanoTime);
    }

    CompletionCoordinator(LongSupplier nanoTime) {
        this.nanoTime = nanoTime;
    }

    /**
     * Replaces the provider and resets the current completion context.
     *
     * @param provider new provider, or null to disable dynamic completion
     */
    void setProvider(CompletionProvider provider) {
        invalidateCompletion();
        completionProvider = provider;
    }

    /**
     * Validates and starts a request, superseding the previous valid request.
     * Rejected requests with valid identifiers receive a static fallback response.
     *
     * @param editor owning editor
     * @param requestId client correlation identifier
     * @param document current document snapshot
     * @param cursor UTF-16 cursor offset
     * @param explicit whether completion was explicitly requested
     */
    void request(NativeCodeMirror editor, String requestId, String document, int cursor, boolean explicit) {
        if (requestId == null || requestId.isBlank() || requestId.length() > MAX_REQUEST_ID_LENGTH) {
            LOGGER.debug("Ignoring completion request with invalid identifier");
            return;
        }
        cancelPendingOperation();
        long now = nanoTime.getAsLong();
        if (lastRequestNanos != 0 && now - lastRequestNanos < MIN_REQUEST_INTERVAL_NANOS) {
            editor.publishCompletion(requestId, null);
            return;
        }
        lastRequestNanos = now;
        var ui = editor.getUI().orElse(null);
        if (editor.isReadOnly() || completionProvider == null || document == null || document.length() > MAX_DOCUMENT_LENGTH
                || cursor < 0 || cursor > document.length() || ui == null) {
            editor.publishCompletion(requestId, null);
            return;
        }
        long generation = completionGeneration;
        try {
            var stage = completionProvider.complete(new CompletionRequest(document, cursor, explicit));
            var operation = new CompletionOperation(stage);
            pendingOperation = operation;
            var reference = new WeakReference<>(editor);
            var uiReference = new WeakReference<>(ui);
            int length = document.length();
            operation.result().orTimeout(COMPLETION_TIMEOUT_SECONDS, TimeUnit.SECONDS).whenComplete((result, error) -> {
                operation.releaseSource();
                if (!(error instanceof CancellationException)) {
                    deliverCompletion(reference, uiReference, generation, requestId, cursor, length,
                            error == null ? result : null);
                }
            });
        } catch (RuntimeException exception) {
            invalidateCompletion();
            LOGGER.debug("Completion provider failed: {}", exception.getClass().getName());
            editor.publishCompletion(requestId, null);
        }
    }

    private static void deliverCompletion(WeakReference<NativeCodeMirror> reference,
                                          WeakReference<UI> uiReference, long generation,
                                          String requestId, int cursor, int length, CompletionResult result) {
        var ui = uiReference.get();
        if (reference.get() == null || ui == null) {
            return;
        }
        try {
            ui.access(() -> {
                var target = reference.get();
                if (target != null && target.isAttached() && target.completionCoordinator().completionGeneration == generation) {
                    var coordinator = target.completionCoordinator();
                    coordinator.pendingOperation = null;
                    target.publishCompletion(requestId, validResult(result, cursor, length));
                }
            });
        } catch (UIDetachedException ignored) {
            // The session closed before the completion could be delivered.
        }
    }

    static CompletionResult validResult(CompletionResult result, int cursor, int length) {
        if (result == null || result.from() > cursor || result.to() < cursor || result.to() > length) {
            return null;
        }
        return new CompletionResult(result.from(), result.to(),
                result.items().subList(0, Math.min(MAX_COMPLETION_ITEMS, result.items().size())));
    }

    /**
     * Cancels the active operation and resets throttling for a changed editor context.
     * Must be called under the Vaadin session lock.
     */
    void invalidateCompletion() {
        lastRequestNanos = 0;
        cancelPendingOperation();
    }

    private void cancelPendingOperation() {
        completionGeneration++;
        var previous = pendingOperation;
        pendingOperation = null;
        if (previous != null) {
            previous.cancel();
        }
    }
}
