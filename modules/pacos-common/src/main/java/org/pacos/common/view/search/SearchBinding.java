package org.pacos.common.view.search;

import java.util.List;
import java.util.Objects;
import java.util.concurrent.Executor;
import java.util.function.Consumer;
import java.util.function.Function;

import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.treegrid.TreeGrid;
import com.vaadin.flow.shared.Registration;

import org.pacos.base.component.search.SearchGridOptions;
import org.pacos.base.component.search.SearchMatch;
import org.pacos.base.component.search.SearchNavigationMode;
import org.pacos.base.component.search.SearchProvider;
import org.pacos.base.component.search.SearchScope;
import org.pacos.base.component.search.SearchState;
import org.pacos.base.component.search.SearchTarget;
import org.pacos.base.component.search.SearchVisibility;

/** Owns one search session, its toolbar, result presentation and activation.
 * All calls and executor callbacks must run under the owning UI lock.
 * Temporary detach invalidates pending work; close is definitive disposal.
 */
public final class SearchBinding<T, K> implements AutoCloseable {

    private final GridSearchAdapter<T, K> adapter;
    private final SearchActivation<T, K> activation;
    private final SearchController<T, K> controller;
    private final PacosSearchBar bar;
    private final Registration detachRegistration;
    private final Registration attachRegistration;
    private boolean closed;
    private boolean suspended;
    private boolean synchronizingSelection;
    private Consumer<SearchState<T, K>> stateListener = state -> { };

    private record Targets<T, K>(
            Function<Consumer<K>, GridSearchAdapter<T, K>> adapterFactory,
            Function<GridSearchAdapter<T, K>, SearchTarget<T, K>> targetFactory) {
    }

    private SearchBinding(Component owner, SearchProvider<T, K> provider, SearchScope<T> scope,
            Executor executor, String placeholder,
            Targets<T, K> targets, Consumer<SearchActivation.Outcome> outcomeListener) {
        Objects.requireNonNull(owner);
        adapter = Objects.requireNonNull(targets.adapterFactory().apply(this::selectionChanged));
        activation = new SearchActivation<>(targets.targetFactory().apply(adapter), executor, outcomeListener);
        controller = new SearchController<>(provider, scope, executor, this::render);
        bar = new PacosSearchBar(placeholder, controller::search, controller::navigate);
        bar.setShortcutScope(owner);
        detachRegistration = owner.addDetachListener(event -> suspend());
        attachRegistration = owner.addAttachListener(event -> resume());
    }

    public static <T, K> SearchBinding<T, K> grid(Grid<T> grid,
            Function<T, K> identity, SearchProvider<T, K> provider, SearchScope<T> scope,
            SearchGridOptions options, Consumer<SearchVisibility<K>> filter, Executor executor) {
        return create(grid, provider, scope, executor, "Search",
                selection -> new GridSearchAdapter<>(grid, identity, options, filter, selection),
                adapter -> adapter, outcome -> { });
    }

    @SuppressWarnings("java:S107") // Public plugin factory; preserve its explicit inputs.
    public static <T, K> SearchBinding<T, K> tree(TreeGrid<T> tree,
            Function<T, K> identity, SearchProvider<T, K> provider, SearchScope<T> scope,
            SearchGridOptions options, Consumer<SearchVisibility<K>> filter, Executor executor,
            Function<SearchMatch<T, K>, List<T>> pathResolver) {
        return create(tree, provider, scope, executor, "Search",
                selection -> new TreeGridSearchAdapter<>(tree, identity, options, filter, selection, pathResolver),
                adapter -> adapter, outcome -> { });
    }

    /** Extension point for lazy tree navigation and optional editor targets. */
    @SuppressWarnings("java:S107") // Public extension point; preserve the plugin contract.
    public static <T, K> SearchBinding<T, K> create(Component owner,
            SearchProvider<T, K> provider, SearchScope<T> scope, Executor executor, String placeholder,
            Function<Consumer<K>, GridSearchAdapter<T, K>> adapterFactory,
            Function<GridSearchAdapter<T, K>, SearchTarget<T, K>> targetFactory,
            Consumer<SearchActivation.Outcome> outcomeListener) {
        return new SearchBinding<>(owner, provider, scope, executor, placeholder,
                new Targets<>(adapterFactory, targetFactory), outcomeListener);
    }

    /** Observes state independently of selection or target activation. */
    public void setStateListener(Consumer<SearchState<T, K>> listener) {
        Objects.requireNonNull(listener);
        if (!closed) {
            stateListener = listener;
        }
    }

    public PacosSearchBar bar() {
        return bar;
    }

    public SearchState<T, K> state() {
        return controller.state();
    }

    public void refresh() {
        if (!closed && !suspended) {
            controller.refresh();
        }
    }

    public void setNavigationMode(SearchNavigationMode mode) {
        if (!closed) {
            controller.setNavigationMode(mode);
        }
    }

    public Span decorateLabel(Span label, T row, String fieldKey, boolean primary) {
        return adapter.decorateLabel(label, row, fieldKey, primary);
    }

    private void selectionChanged(K key) {
        if (!closed && !suspended && !synchronizingSelection) {
            synchronizingSelection = true;
            activation.invalidate();
            try {
                controller.select(key);
            } finally {
                synchronizingSelection = false;
            }
        }
    }

    @SuppressWarnings("java:S2589") // Adapter and activation callbacks may close this binding reentrantly.
    private void render(SearchState<T, K> state) {
        if (closed) {
            return;
        }
        bar.render(state);
        adapter.applyState(state);
        if (!synchronizingSelection) {
            activation.activate(state);
        }
        if (!closed && controller.state() == state) {
            stateListener.accept(state);
        }
    }

    private void suspend() {
        if (!closed) {
            suspended = true;
            controller.search("");
        }
    }

    private void resume() {
        if (!closed && suspended) {
            suspended = false;
            controller.search(bar.query());
        }
    }

    @Override
    public void close() {
        if (!closed) {
            closed = true;
            detachRegistration.remove();
            attachRegistration.remove();
            controller.close();
            stateListener = state -> { };
            try {
                activation.close();
            } finally {
                try {
                    adapter.close();
                } finally {
                    bar.close();
                }
            }
        }
    }
}
