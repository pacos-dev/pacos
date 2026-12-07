package org.pacos.common.view.search;

import java.util.List;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Function;

import com.vaadin.flow.component.treegrid.TreeGrid;

import org.pacos.base.component.search.FieldMatch;
import org.pacos.base.component.search.SearchGridOptions;
import org.pacos.base.component.search.SearchMatch;
import org.pacos.base.component.search.SearchTarget;
import org.pacos.base.component.search.SearchVisibility;

/** Tree adapter supporting canonical in-memory paths or consumer-owned lazy reveal.
 * Lazy adapters can resolve each path segment and scroll by index without loading the full tree.
 */
public final class TreeGridSearchAdapter<T, K> extends GridSearchAdapter<T, K> {

    private final TreeGrid<T> tree;
    private final Function<SearchMatch<T, K>, List<T>> pathResolver;

    public TreeGridSearchAdapter(TreeGrid<T> tree, Function<T, K> identity, SearchGridOptions options,
            Consumer<SearchVisibility<K>> filter, Consumer<K> selectionChanged,
            Function<SearchMatch<T, K>, List<T>> pathResolver) {
        super(tree, identity, options, filter, selectionChanged);
        this.tree = tree;
        this.pathResolver = Objects.requireNonNull(pathResolver);
    }

    /** Returns the shared Grid adapter with a consumer-owned lazy reveal target.
     * The supplied target must honor options and check the current-request guard.
     */
    public static <T, K> GridSearchAdapter<T, K> lazy(TreeGrid<T> tree, Function<T, K> identity,
            SearchGridOptions options, Consumer<SearchVisibility<K>> filter,
            Consumer<K> selectionChanged, SearchTarget<T, K> target) {
        Objects.requireNonNull(target);
        return new GridSearchAdapter<>(tree, identity, options, filter, selectionChanged) {
            private boolean disposed;

            @Override
            public CompletionStage<Boolean> reveal(SearchMatch<T, K> match, FieldMatch occurrence,
                    String query, BooleanSupplier isCurrent) {
                if (disposed || !isCurrent.getAsBoolean()) {
                    return CompletableFuture.completedFuture(false);
                }
                return target.reveal(match, occurrence, query, () -> !disposed && isCurrent.getAsBoolean());
            }

            @Override
            public void clear() {
                target.clear();
            }

            @Override
            public void close() {
                if (!disposed) {
                    disposed = true;
                    try {
                        target.clear();
                    } finally {
                        super.close();
                    }
                }
            }
        };
    }

    @Override
    protected boolean revealRow(SearchMatch<T, K> match, BooleanSupplier isCurrent) {
        List<T> path = pathResolver.apply(match);
        if (path.isEmpty() || !Objects.equals(key(path.getLast()), match.key())
                || !path.subList(0, path.size() - 1).stream().map(this::key).toList().equals(match.ancestorKeys())) {
            return false;
        }
        if (options().expandAncestors()) {
            for (T ancestor : path.subList(0, path.size() - 1)) {
                if (!isCurrent.getAsBoolean()) {
                    return false;
                }
                tree.expand(ancestor);
            }
        }
        return revealCanonicalRow(path.getLast(), isCurrent);
    }
}
