package org.pacos.common.view.search;

import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Executor;
import java.util.function.Consumer;

import org.pacos.base.component.search.SearchMatch;
import org.pacos.base.component.search.SearchProvider;
import org.pacos.base.component.search.SearchScope;

/** Per-view search state. Calls and completions must be serialized by the owning executor.
 * The executor must run continuations under the owning UI lock for Vaadin consumers.
 */
public final class SearchController<T, K> implements AutoCloseable {

    public record State<T, K>(String query, List<SearchMatch<T, K>> matches,
                              int activeIndex, boolean pending, Throwable error) {

        public State {
            matches = List.copyOf(matches);
        }

        public SearchMatch<T, K> activeMatch() {
            return activeIndex < 0 ? null : matches.get(activeIndex);
        }
    }

    private final SearchProvider<T, K> provider;
    private final SearchScope<T> scope;
    private final Executor executor;
    private final Consumer<State<T, K>> listener;
    private State<T, K> state = new State<>("", List.of(), -1, false, null);
    private long generation;
    private boolean closed;

    public SearchController(SearchProvider<T, K> provider, SearchScope<T> scope,
            Executor executor, Consumer<State<T, K>> listener) {
        this.provider = Objects.requireNonNull(provider);
        this.scope = Objects.requireNonNull(scope);
        this.executor = Objects.requireNonNull(executor);
        this.listener = Objects.requireNonNull(listener);
    }

    public State<T, K> state() {
        return state;
    }

    public void search(String query) {
        String normalized = query == null ? "" : query.strip();
        if (!closed && !normalized.equals(state.query())) {
            request(normalized, null);
        }
    }

    public void refresh() {
        if (!closed && !state.query().isEmpty()) {
            SearchMatch<T, K> active = state.activeMatch();
            request(state.query(), active == null ? null : active.key());
        }
    }

    /** Flush a pending field value before navigation; a changed query selects its first result. */
    public void navigate(String currentQuery, int direction) {
        if (closed) {
            return;
        }
        String normalized = currentQuery == null ? "" : currentQuery.strip();
        if (!normalized.equals(state.query())) {
            search(normalized);
        } else if (!state.pending() && !state.matches().isEmpty()) {
            int index = (int) Math.floorMod((long) state.activeIndex() + direction,
                    (long) state.matches().size());
            publish(new State<>(state.query(), state.matches(), index, false, null));
        }
    }

    /** Synchronizes selection without requiring a new provider request. */
    public void select(K key) {
        if (closed || state.pending()) {
            return;
        }
        int index = indexOf(state.matches(), key);
        if (index >= 0 && index != state.activeIndex()) {
            publish(new State<>(state.query(), state.matches(), index, false, null));
        }
    }

    private void request(String query, K previousKey) {
        long request = ++generation;
        if (query.isEmpty()) {
            publish(new State<>(query, List.of(), -1, false, null));
            return;
        }
        publish(new State<>(query, List.of(), -1, true, null));
        if (closed || request != generation) {
            return;
        }
        CompletionStage<List<SearchMatch<T, K>>> result;
        try {
            result = Objects.requireNonNull(provider.search(query, scope));
        } catch (RuntimeException error) {
            complete(request, query, previousKey, null, error);
            return;
        }
        result.whenCompleteAsync((matches, error) ->
                complete(request, query, previousKey, matches, error), executor);
    }

    private void complete(long request, String query, K previousKey,
            List<SearchMatch<T, K>> matches, Throwable error) {
        if (closed || request != generation) {
            return;
        }
        if (error != null) {
            publish(new State<>(query, List.of(), -1, false, error));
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
            publish(new State<>(query, List.of(), -1, false, invalid));
            return;
        }
        int index = indexOf(snapshot, previousKey);
        publish(new State<>(query, snapshot,
                index >= 0 ? index : snapshot.isEmpty() ? -1 : 0, false, null));
    }

    private static <T, K> int indexOf(List<SearchMatch<T, K>> matches, K key) {
        for (int index = 0; index < matches.size(); index++) {
            if (Objects.equals(matches.get(index).key(), key)) {
                return index;
            }
        }
        return -1;
    }

    private void publish(State<T, K> next) {
        state = next;
        listener.accept(next);
    }

    @Override
    public void close() {
        closed = true;
        generation++;
        state = new State<>("", List.of(), -1, false, null);
    }
}
