package org.pacos.common.view.search;

import java.util.Objects;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Executor;
import java.util.function.Consumer;

import org.pacos.base.component.search.SearchState;
import org.pacos.base.component.search.SearchTarget;

/** Bridges search state to a view and rejects superseded activation completions.
 * Calls and callbacks must be serialized under the owning view's executor.
 */
public final class SearchActivation<T, K> implements AutoCloseable {

    public enum Status {
        ACCEPTED, REJECTED, FAILED
    }

    public record Outcome(Status status, Throwable error) {
    }

    private final SearchTarget<T, K> target;
    private final Executor executor;
    private final Consumer<Outcome> listener;
    private long generation;
    private boolean closed;

    public SearchActivation(SearchTarget<T, K> target, Executor executor, Consumer<Outcome> listener) {
        this.target = Objects.requireNonNull(target);
        this.executor = Objects.requireNonNull(executor);
        this.listener = Objects.requireNonNull(listener);
    }

    public void activate(SearchState<T, K> state) {
        if (closed) {
            return;
        }
        long request = ++generation;
        target.clear();
        if (!isCurrent(request) || state.pending() || state.activeMatch() == null) {
            return;
        }
        CompletionStage<Boolean> result;
        try {
            result = Objects.requireNonNull(target.reveal(state.activeMatch(), state.activeOccurrence(),
                    state.query(), () -> isCurrent(request)));
        } catch (RuntimeException error) {
            complete(request, false, error);
            return;
        }
        result.whenCompleteAsync((accepted, error) -> complete(request, accepted, error), executor);
    }

    private boolean isCurrent(long request) {
        return !closed && request == generation;
    }

    private void complete(long request, Boolean accepted, Throwable error) {
        if (!isCurrent(request)) {
            return;
        }
        Status status = Boolean.TRUE.equals(accepted) ? Status.ACCEPTED : Status.REJECTED;
        if (error != null) {
            status = Status.FAILED;
        }
        listener.accept(new Outcome(status, error));
    }

    /** Invalidates pending reveal without clearing the newly selected page. */
    public void invalidate() {
        if (!closed) {
            generation++;
        }
    }

    @Override
    public void close() {
        if (!closed) {
            closed = true;
            generation++;
            target.clear();
        }
    }
}
