package org.pacos.common.view.search;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.pacos.base.component.search.SearchField;
import org.pacos.base.component.search.SearchMatch;
import org.pacos.base.component.search.SearchScope;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class InMemorySearchProviderTest {

    private final List<String> visitedChildren = new ArrayList<>();
    private final List<String> indexedContent = new ArrayList<>();
    private final Node root = new Node("root", "Connection", List.of(
            new Node("folder", "Schema", List.of(
                    new Node("table", "Users", List.of(new Node("column", "user_id", List.of())))))));
    private final InMemorySearchProvider<Node, String> provider = new InMemorySearchProvider<>(
            () -> List.of(root), node -> {
                visitedChildren.add(node.key());
                return node.children();
            }, Node::key, node -> List.of(new SearchField("name", "Name", node.label(),
                    SearchField.Kind.ROW, null)), node -> {
                indexedContent.add(node.key());
                return node.key().equals("folder") ? List.of(new SearchField("description", "Description",
                        "user user", SearchField.Kind.CONTENT, "description")) : List.of();
            });

    @Test
    void whenSearchTreeThenReturnPreorderMatchesAndAncestorKeys() {
        var results = search(SearchScope.all());

        assertEquals(List.of("folder", "table", "column"), keys(results));
        assertEquals(List.of("root"), results.getFirst().ancestorKeys());
        assertEquals(List.of("root", "folder", "table"), results.getLast().ancestorKeys());
        assertFalse(results.getFirst().hasRowMatch());
        assertEquals(2, results.getFirst().contentMatchCount());
    }

    @Test
    void whenPruneTableThenDoNotFetchOrIndexColumns() {
        var scope = new SearchScope<Node>(10, node -> true, node -> !node.key().equals("table"), true);

        assertEquals(List.of("folder", "table"), keys(search(scope)));
        assertFalse(visitedChildren.contains("table"));
        assertFalse(indexedContent.contains("column"));
    }

    @Test
    void whenSkipFolderThenStillTraverseAndRetainItsPath() {
        var scope = new SearchScope<Node>(2, node -> !node.key().equals("folder"), node -> true, true);
        var results = search(scope);

        assertEquals(List.of("table"), keys(results));
        assertEquals(List.of("root", "folder"), results.getFirst().ancestorKeys());
        assertFalse(indexedContent.contains("folder"));
        assertFalse(visitedChildren.contains("table"));
    }

    @Test
    void whenContentExcludedThenDoNotInvokeContentExtractor() {
        var scope = new SearchScope<Node>(10, node -> true, node -> true, false);

        assertEquals(List.of("table", "column"), keys(search(scope)));
        assertTrue(indexedContent.isEmpty());
    }

    @Test
    void whenFlatSearchThenMatchContentOnlyRowsWithoutAncestors() {
        var flat = InMemorySearchProvider.flat(() -> List.of("account"), value -> value,
                value -> List.of(new SearchField("title", null, value, SearchField.Kind.ROW, null)),
                value -> List.of(new SearchField("body", null, "user", SearchField.Kind.CONTENT, "body")));
        var match = flat.search("user", SearchScope.all()).toCompletableFuture().join().getFirst();

        assertFalse(match.hasRowMatch());
        assertEquals(1, match.contentMatchCount());
        assertTrue(match.ancestorKeys().isEmpty());
    }

    @Test
    void whenBlankQueryThenDoNotTraverseOrIndex() {
        assertTrue(provider.search(" ", SearchScope.all()).toCompletableFuture().join().isEmpty());
        assertTrue(visitedChildren.isEmpty());
        assertTrue(indexedContent.isEmpty());
    }

    @Test
    void whenDuplicateRowIdentityThenRejectInvalidTree() {
        var duplicate = InMemorySearchProvider.flat(() -> List.of("user", "user"), value -> value,
                value -> List.of(), value -> List.of());
        var scope = SearchScope.<String>all();

        assertThrows(IllegalArgumentException.class, () -> duplicate.search("user", scope));
    }

    private List<SearchMatch<Node, String>> search(SearchScope<Node> scope) {
        return provider.search("user", scope).toCompletableFuture().join();
    }

    private static List<String> keys(List<SearchMatch<Node, String>> matches) {
        return matches.stream().map(SearchMatch::key).toList();
    }

    private record Node(String key, String label, List<Node> children) {
    }
}
