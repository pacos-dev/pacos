package org.pacos.common.view.search;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Function;

import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.shared.Registration;

import org.pacos.base.component.search.FieldMatch;
import org.pacos.base.component.search.SearchGridOptions;
import org.pacos.base.component.search.SearchMatch;
import org.pacos.base.component.search.SearchState;
import org.pacos.base.component.search.SearchTarget;
import org.pacos.base.component.search.SearchVisibility;

/** Integrates search with an existing Grid without replacing its data provider.
 * The filter callback owns a separate search visibility slot and refreshes the provider.
 * Use a no-op callback only in highlight-only mode.
 */
public class GridSearchAdapter<T, K> implements SearchTarget<T, K>, AutoCloseable {

    private final Grid<T> grid;
    private final Function<T, K> identity;
    private final SearchGridOptions options;
    private final Consumer<SearchVisibility<K>> filter;
    private final Registration selectionRegistration;
    private Map<K, SearchMatch<T, K>> matches = Map.of();
    private List<SearchMatch<T, K>> lastResults = List.of();
    private SearchVisibility<K> visibility = SearchVisibility.unrestricted();
    private String query = "";
    private boolean closed;

    public GridSearchAdapter(Grid<T> grid, Function<T, K> identity, SearchGridOptions options,
            Consumer<SearchVisibility<K>> filter, Consumer<K> selectionChanged) {
        this.grid = Objects.requireNonNull(grid);
        this.identity = Objects.requireNonNull(identity);
        this.options = Objects.requireNonNull(options);
        this.filter = Objects.requireNonNull(filter);
        Objects.requireNonNull(selectionChanged);
        selectionRegistration = grid.addSelectionListener(event -> {
            if (!closed && options.synchronizeSelection() && event.isFromClient()) {
                event.getFirstSelectedItem().map(identity).ifPresent(selectionChanged);
            }
        });
    }

    /** Updates filtering and renderer state before activation. Navigation alone need not refresh rows. */
    public void applyState(SearchState<T, K> state) {
        if (closed) {
            return;
        }
        boolean active = !state.query().isBlank() && !state.pending() && state.error() == null;
        SearchVisibility<K> nextVisibility = active && options.mode().filters()
                ? SearchVisibility.matching(state.matches()) : SearchVisibility.unrestricted();
        if (lastResults.equals(state.matches()) && query.equals(state.query()) && visibility.equals(nextVisibility)) {
            return;
        }
        query = state.query();
        lastResults = state.matches();
        Map<K, SearchMatch<T, K>> indexed = new HashMap<>();
        if (active) {
            state.matches().forEach(match -> indexed.put(match.key(), match));
        }
        matches = Map.copyOf(indexed);
        boolean updateFilter = !visibility.equals(nextVisibility);
        visibility = nextVisibility;
        if (updateFilter) {
            filter.accept(visibility);
        } else {
            grid.getDataProvider().refreshAll();
        }
    }

    /** Decorates only the supplied text label; use primary=false for secondary columns. */
    public Span decorateLabel(Span label, T item, String fieldKey, boolean primary) {
        return SearchResultRenderer.decorate(label, fieldKey, query, matches.get(identity.apply(item)),
                options.mode().highlights(), primary && options.showContentMatchCount());
    }

    public SearchVisibility<K> visibility() {
        return visibility;
    }

    @Override
    public CompletionStage<Boolean> reveal(SearchMatch<T, K> match, FieldMatch occurrence,
            String query, BooleanSupplier isCurrent) {
        if (closed || !isCurrent.getAsBoolean()) {
            return CompletableFuture.completedFuture(false);
        }
        return CompletableFuture.completedFuture(revealRow(match, isCurrent));
    }

    protected boolean revealRow(SearchMatch<T, K> match, BooleanSupplier isCurrent) {
        return revealCanonicalRow(match.item(), isCurrent);
    }

    protected final boolean revealCanonicalRow(T item, BooleanSupplier isCurrent) {
        if (!isCurrent.getAsBoolean()) {
            return false;
        }
        if (options.selectResult() && grid.getSelectedItems().stream().noneMatch(selected ->
                Objects.equals(key(selected), key(item)))) {
            grid.select(item);
        }
        if (isCurrent.getAsBoolean() && options.scrollToResult() && grid.isAttached()) {
            grid.scrollToItem(item);
        }
        return isCurrent.getAsBoolean();
    }

    protected final SearchGridOptions options() {
        return options;
    }

    protected final K key(T item) {
        return identity.apply(item);
    }

    @Override
    public void close() {
        if (!closed) {
            closed = true;
            selectionRegistration.remove();
            matches = Map.of();
            lastResults = List.of();
            query = "";
            boolean wasFiltered = visibility.filtered();
            visibility = SearchVisibility.unrestricted();
            if (wasFiltered) {
                filter.accept(visibility);
            } else {
                grid.getDataProvider().refreshAll();
            }
        }
    }
}
