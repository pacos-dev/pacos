package org.pacos.common.view.search;

import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Executor;
import java.util.function.Consumer;

import org.pacos.base.component.search.FieldMatch;
import org.pacos.base.component.search.SearchMatch;
import org.pacos.base.component.search.SearchNavigationMode;
import org.pacos.base.component.search.SearchProvider;
import org.pacos.base.component.search.SearchScope;

/** Per-view search state. Calls and completions must be serialized by the owning executor.
 * The executor must run continuations under the owning UI lock for Vaadin consumers.
 */
public final class SearchController<T, K> implements AutoCloseable {

    public record State<T, K>(String query, List<SearchMatch<T, K>> matches,
                              int activeIndex, int activeFieldIndex, SearchNavigationMode mode,
                              boolean pending, Throwable error) {

        public State {
            matches = List.copyOf(matches);
        }

        public SearchMatch<T, K> activeMatch() {
            return activeIndex < 0 ? null : matches.get(activeIndex);
        }

        public FieldMatch activeOccurrence() {
            if (activeFieldIndex < 0) {
                return null;
            }
            SearchMatch<T, K> match = activeMatch();
            return match == null ? null : match.fields().get(activeFieldIndex);
        }

        public int resultCount() {
            return SearchPosition.count(matches, mode);
        }

        public int resultNumber() {
            return new SearchPosition(activeIndex, activeFieldIndex).ordinal(matches, mode) + 1;
        }
    }

    private final SearchProvider<T, K> provider;
    private final SearchScope<T> scope;
    private final Executor executor;
    private final Consumer<State<T, K>> listener;
    private SearchNavigationMode mode;
    private State<T, K> state;
    private K refreshKey;
    private FieldMatch refreshOccurrence;
    private long generation;
    private boolean closed;

    public SearchController(SearchProvider<T, K> provider, SearchScope<T> scope,
            Executor executor, Consumer<State<T, K>> listener) {
        this(provider, scope, executor, listener, SearchNavigationMode.ITEM);
    }

    public SearchController(SearchProvider<T, K> provider, SearchScope<T> scope,
            Executor executor, Consumer<State<T, K>> listener, SearchNavigationMode mode) {
        this.provider = Objects.requireNonNull(provider);
        this.scope = Objects.requireNonNull(scope);
        this.executor = Objects.requireNonNull(executor);
        this.listener = Objects.requireNonNull(listener);
        this.mode = Objects.requireNonNull(mode);
        state = empty("", false, null);
    }

    public State<T, K> state() {
        return state;
    }

    public void search(String query) {
        String normalized = normalize(query);
        if (!closed && !normalized.equals(state.query())) {
            request(normalized, null, null);
        }
    }

    public void refresh() {
        if (!closed && !state.query().isEmpty()) {
            SearchMatch<T, K> active = state.activeMatch();
            K activeKey = active == null ? null : active.key();
            request(state.query(), state.pending() ? refreshKey : activeKey,
                    state.pending() ? refreshOccurrence : state.activeOccurrence());
        }
    }

    public void setNavigationMode(SearchNavigationMode mode) {
        Objects.requireNonNull(mode);
        if (closed || this.mode == mode) {
            return;
        }
        this.mode = mode;
        updatePosition(SearchPosition.atRow(state.activeIndex(), mode));
    }

    /** Flush a pending field value before navigation; a changed query selects its first result. */
    public void navigate(String currentQuery, int direction) {
        if (closed) {
            return;
        }
        String normalized = normalize(currentQuery);
        if (!normalized.equals(state.query())) {
            search(normalized);
        } else if (!state.pending() && state.resultCount() > 0) {
            int ordinal = (int) Math.floorMod((long) state.resultNumber() - 1 + direction,
                    (long) state.resultCount());
            updatePosition(SearchPosition.fromOrdinal(state.matches(), mode, ordinal));
        }
    }

    /** Synchronizes selection without requiring a new provider request or resetting an active field. */
    public void select(K key) {
        if (closed || state.pending()) {
            return;
        }
        for (int index = 0; index < state.matches().size(); index++) {
            if (Objects.equals(state.matches().get(index).key(), key)) {
                if (index != state.activeIndex()) {
                    updatePosition(SearchPosition.atRow(index, mode));
                }
                return;
            }
        }
    }

    private void updatePosition(SearchPosition position) {
        publish(new State<>(state.query(), state.matches(), position.row(), position.field(),
                mode, state.pending(), state.error()));
    }

    private void request(String query, K previousKey, FieldMatch previousOccurrence) {
        long request = ++generation;
        refreshKey = previousKey;
        refreshOccurrence = previousOccurrence;
        if (query.isEmpty()) {
            publish(empty(query, false, null));
            return;
        }
        publish(empty(query, true, null));
        if (closed || request != generation) {
            return;
        }
        CompletionStage<List<SearchMatch<T, K>>> result;
        try {
            result = Objects.requireNonNull(provider.search(query, scope));
        } catch (RuntimeException error) {
            complete(request, query, previousKey, previousOccurrence, null, error);
            return;
        }
        result.whenCompleteAsync((matches, error) ->
                complete(request, query, previousKey, previousOccurrence, matches, error), executor);
    }

    private void complete(long request, String query, K previousKey, FieldMatch previousOccurrence,
            List<SearchMatch<T, K>> matches, Throwable error) {
        if (closed || request != generation) {
            return;
        }
        refreshKey = null;
        refreshOccurrence = null;
        if (error != null) {
            publish(empty(query, false, error));
            return;
        }
        List<SearchMatch<T, K>> snapshot;
        try {
            snapshot = List.copyOf(matches);
            Set<K> keys = new HashSet<>();
            for (SearchMatch<T, K> match : snapshot) {
                if (!keys.add(match.key())) {
                    throw new IllegalArgumentException("Duplicate search result key");
                }
            }
        } catch (RuntimeException invalid) {
            publish(empty(query, false, invalid));
            return;
        }
        SearchPosition position = SearchPosition.restore(snapshot, mode, previousKey, previousOccurrence);
        publish(new State<>(query, snapshot, position.row(), position.field(), mode, false, null));
    }

    private State<T, K> empty(String query, boolean pending, Throwable error) {
        return new State<>(query, List.of(), -1, -1, mode, pending, error);
    }

    private static String normalize(String query) {
        return query == null ? "" : query.strip();
    }

    private void publish(State<T, K> next) {
        state = next;
        listener.accept(next);
    }

    @Override
    public void close() {
        closed = true;
        generation++;
        refreshKey = null;
        refreshOccurrence = null;
        state = empty("", false, null);
    }
}
