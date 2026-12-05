package org.pacos.common.view.search;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.function.Function;
import java.util.function.Supplier;

import org.pacos.base.component.search.SearchEntry;
import org.pacos.base.component.search.SearchField;
import org.pacos.base.component.search.SearchMatch;
import org.pacos.base.component.search.SearchProvider;
import org.pacos.base.component.search.SearchScope;

/** Searches an authorized in-memory snapshot in root/child order.
 * The row and content extractors are separate so excluded content is never loaded.
 */
public final class InMemorySearchProvider<T, K> implements SearchProvider<T, K> {

    private final Supplier<List<T>> roots;
    private final Function<T, List<T>> children;
    private final Function<T, K> identity;
    private final Function<T, List<SearchField>> rowFields;
    private final Function<T, List<SearchField>> contentFields;

    public InMemorySearchProvider(Supplier<List<T>> roots, Function<T, List<T>> children,
            Function<T, K> identity, Function<T, List<SearchField>> rowFields,
            Function<T, List<SearchField>> contentFields) {
        this.roots = Objects.requireNonNull(roots);
        this.children = Objects.requireNonNull(children);
        this.identity = Objects.requireNonNull(identity);
        this.rowFields = Objects.requireNonNull(rowFields);
        this.contentFields = Objects.requireNonNull(contentFields);
    }

    public static <T, K> InMemorySearchProvider<T, K> flat(Supplier<List<T>> rows,
            Function<T, K> identity, Function<T, List<SearchField>> rowFields,
            Function<T, List<SearchField>> contentFields) {
        return new InMemorySearchProvider<>(rows, row -> List.of(), identity, rowFields, contentFields);
    }

    @Override
    public CompletionStage<List<SearchMatch<T, K>>> search(String query, SearchScope<T> scope) {
        if (query == null || query.isBlank()) {
            return CompletableFuture.completedFuture(List.of());
        }
        List<SearchMatch<T, K>> matches = new ArrayList<>();
        Set<K> visited = new HashSet<>();
        Deque<Node<T, K>> pending = new ArrayDeque<>();
        enqueue(pending, roots.get(), List.of());
        while (!pending.isEmpty()) {
            Node<T, K> node = pending.pop();
            K key = Objects.requireNonNull(identity.apply(node.item()), "row key");
            if (!visited.add(key)) {
                throw new IllegalArgumentException("Duplicate row identity in search tree");
            }
            int depth = node.ancestors().size();
            if (scope.includes(node.item(), depth)) {
                collect(query, scope.includeContent(), node, key, matches);
            }
            if (scope.traverses(node.item(), depth)) {
                List<K> path = new ArrayList<>(node.ancestors());
                path.add(key);
                enqueue(pending, children.apply(node.item()), List.copyOf(path));
            }
        }
        return CompletableFuture.completedFuture(List.copyOf(matches));
    }

    private void collect(String query, boolean includeContent, Node<T, K> node, K key,
            List<SearchMatch<T, K>> matches) {
        List<SearchField> fields = new ArrayList<>(rowFields.apply(node.item()));
        if (includeContent) {
            fields.addAll(contentFields.apply(node.item()));
        }
        var entry = new SearchEntry<>(key, node.item(), fields);
        LiteralSearchMatcher.match(entry, query, includeContent)
                .map(match -> new SearchMatch<>(match.key(), match.item(), match.fields(), node.ancestors()))
                .ifPresent(matches::add);
    }

    private void enqueue(Deque<Node<T, K>> pending, List<T> items, List<K> ancestors) {
        for (int index = items.size() - 1; index >= 0; index--) {
            pending.push(new Node<>(items.get(index), ancestors));
        }
    }

    private record Node<T, K>(T item, List<K> ancestors) {
    }
}
