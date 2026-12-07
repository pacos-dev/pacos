package org.pacos.common.view.search;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;

import com.vaadin.flow.component.treegrid.TreeGrid;
import com.vaadin.flow.data.provider.hierarchy.HierarchicalDataProvider;
import com.vaadin.flow.data.provider.hierarchy.TreeData;
import com.vaadin.flow.data.provider.hierarchy.TreeDataProvider;
import org.junit.jupiter.api.Test;
import org.pacos.base.component.search.FieldMatch;
import org.pacos.base.component.search.SearchField;
import org.pacos.base.component.search.SearchGridOptions;
import org.pacos.base.component.search.SearchMatch;
import org.pacos.base.component.search.SearchMode;
import org.pacos.base.component.search.SearchNavigationMode;
import org.pacos.base.component.search.SearchState;
import org.pacos.base.component.search.SearchTarget;
import org.pacos.base.component.search.SearchVisibility;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

class TreeGridSearchAdapterTest {

    private final TreeGrid<String> tree = tree();
    private final SearchMatch<String, String> match = new SearchMatch<>("leaf", "leaf",
            List.of(new FieldMatch("name", "Name", SearchField.Kind.ROW, null, 0, 4)),
            List.of("root", "folder"));

    @Test
    void whenPathIsEmptyThenRejectReveal() {
        assertInvalidPath(List.of());
    }

    @Test
    void whenPathEndsWithDifferentItemThenRejectReveal() {
        assertInvalidPath(List.of("root", "folder"));
    }

    @Test
    void whenPathHasDifferentAncestorsThenRejectReveal() {
        assertInvalidPath(List.of("root", "leaf"));
    }

    @Test
    void whenExpansionDisabledThenSelectWithoutExpandingAncestors() {
        var options = new SearchGridOptions(SearchMode.HIGHLIGHT, true, false, false, false, false);
        try (var adapter = new TreeGridSearchAdapter<>(tree, item -> item, options,
                ignored -> {}, ignored -> {}, ignored -> List.of("root", "folder", "leaf"))) {
            assertTrue(adapter.reveal(match, null, "leaf", () -> true).toCompletableFuture().join());
            assertFalse(tree.isExpanded("root"));
            assertEquals("leaf", tree.asSingleSelect().getValue());
        }
    }

    @Test
    void whenRequestBecomesStaleDuringExpansionThenStopRevealing() {
        var current = new AtomicBoolean(true);
        tree.addExpandListener(event -> current.set(false));
        try (var adapter = new TreeGridSearchAdapter<>(tree, item -> item, SearchGridOptions.defaults(),
                ignored -> {}, ignored -> {}, ignored -> List.of("root", "folder", "leaf"))) {
            assertFalse(adapter.reveal(match, null, "leaf", current::get).toCompletableFuture().join());
            assertTrue(tree.isExpanded("root"));
            assertFalse(tree.isExpanded("folder"));
            assertTrue(tree.getSelectedItems().isEmpty());
        }
    }

    @Test
    void whenLazyRevealIsCurrentThenDelegateAndInvalidateGuardOnClose() {
        var guard = new AtomicReference<BooleanSupplier>();
        var requests = new ArrayList<SearchMatch<String, String>>();
        SearchTarget<String, String> target = (result, occurrence, query, isCurrent) -> {
            requests.add(result);
            guard.set(isCurrent);
            return CompletableFuture.completedFuture(true);
        };
        var current = new AtomicBoolean(true);
        try (var adapter = TreeGridSearchAdapter.lazy(tree, item -> item, SearchGridOptions.defaults(),
                ignored -> {}, ignored -> {}, target)) {
            assertTrue(adapter.reveal(match, null, "leaf", current::get).toCompletableFuture().join());
            assertEquals(List.of(match), requests);
            assertTrue(guard.get().getAsBoolean());
            current.set(false);
            assertFalse(guard.get().getAsBoolean());
            assertFalse(adapter.reveal(match, null, "leaf", current::get).toCompletableFuture().join());
            current.set(true);
            adapter.close();
            assertFalse(guard.get().getAsBoolean());
            assertFalse(adapter.reveal(match, null, "leaf", current::get).toCompletableFuture().join());
            assertEquals(1, requests.size());
        }
    }

    @Test
    @SuppressWarnings("unchecked")
    void whenLazyAdapterClearedAndClosedThenClearTargetOnlyOncePerOperation() {
        SearchTarget<String, String> target = mock(SearchTarget.class);
        var adapter = TreeGridSearchAdapter.lazy(tree, item -> item, SearchGridOptions.defaults(),
                ignored -> {}, ignored -> {}, target);

        adapter.clear();
        adapter.close();
        adapter.close();

        verify(target, times(2)).clear();
    }

    @Test
    @SuppressWarnings("unchecked")
    void whenLazyTargetClearFailsThenStillRestoreSearchVisibility() {
        SearchTarget<String, String> target = mock(SearchTarget.class);
        var filters = new ArrayList<SearchVisibility<String>>();
        var adapter = TreeGridSearchAdapter.lazy(tree, item -> item, SearchGridOptions.defaults(),
                filters::add, ignored -> {}, target);
        adapter.applyState(new SearchState<>("leaf", List.of(match), 0, -1,
                SearchNavigationMode.ITEM, false, null));
        doThrow(new IllegalStateException("Clear failed")).when(target).clear();

        assertThrows(IllegalStateException.class, adapter::close);
        assertFalse(adapter.visibility().filtered());
        assertEquals(2, filters.size());
        assertFalse(adapter.reveal(match, null, "leaf", () -> true).toCompletableFuture().join());
    }

    private void assertInvalidPath(List<String> path) {
        try (var adapter = new TreeGridSearchAdapter<>(tree, item -> item, SearchGridOptions.defaults(),
                ignored -> {}, ignored -> {}, ignored -> path)) {
            assertFalse(adapter.reveal(match, null, "leaf", () -> true).toCompletableFuture().join());
            assertTrue(tree.getSelectedItems().isEmpty());
            assertFalse(tree.isExpanded("root"));
        }
    }

    private static TreeGrid<String> tree() {
        var tree = new TreeGrid<String>();
        var data = new TreeData<String>();
        data.addRootItems("root");
        data.addItem("root", "folder");
        data.addItem("folder", "leaf");
        tree.setDataProvider(new TreeDataProvider<>(data, HierarchicalDataProvider.HierarchyFormat.FLATTENED));
        return tree;
    }
}
