package org.pacos.common.view.search;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import com.vaadin.flow.component.grid.Grid;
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
import org.pacos.base.component.search.SearchVisibility;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GridSearchAdapterTest {

    @Test
    void whenFilterTreeThenRetainAllAncestorsOfContentMatch() {
        Grid<String> grid = new Grid<>();
        List<SearchVisibility<String>> filters = new ArrayList<>();
        var adapter = new GridSearchAdapter<>(grid, item -> item, SearchGridOptions.defaults(),
                filters::add, key -> { });
        var match = match("leaf", List.of("root", "folder"));
        adapter.applyState(state("user", List.of(match), 0, false));

        assertEquals(Set.of("root", "folder", "leaf"), adapter.visibility().visibleKeys());
        assertFalse(adapter.visibility().includes("other"));
        adapter.applyState(state("", List.of(), -1, false));
        assertTrue(adapter.visibility().includes("other"));
        assertEquals(2, filters.size());
        adapter.close();
    }

    @Test
    void whenNoResultsThenFilterAllRowsButPendingQueryDoesNotHideEverything() {
        Grid<String> grid = new Grid<>();
        var adapter = new GridSearchAdapter<>(grid, item -> item, SearchGridOptions.defaults(),
                filter -> { }, key -> { });
        adapter.applyState(state("user", List.of(), -1, true));
        assertTrue(adapter.visibility().includes("other"));
        adapter.applyState(state("user", List.of(), -1, false));
        assertFalse(adapter.visibility().includes("other"));
        adapter.close();
    }

    @Test
    void whenHighlightOnlyThenNeverApplyFilter() {
        Grid<String> grid = new Grid<>();
        List<SearchVisibility<String>> filters = new ArrayList<>();
        var options = new SearchGridOptions(SearchMode.HIGHLIGHT, true, false, false, true, false);
        var adapter = new GridSearchAdapter<>(grid, item -> item, options, filters::add, key -> { });
        adapter.applyState(state("user", List.of(match("leaf", List.of())), 0, false));

        assertTrue(adapter.visibility().includes("other"));
        adapter.close();
        assertTrue(filters.isEmpty());
    }

    @Test
    void whenRevealTreeMatchThenExpandCanonicalAncestorsAndSelectLeaf() {
        TreeGrid<String> tree = new TreeGrid<>();
        TreeData<String> data = new TreeData<>();
        data.addRootItems("root");
        data.addItem("root", "folder");
        data.addItem("folder", "leaf");
        tree.setDataProvider(new TreeDataProvider<>(data, HierarchicalDataProvider.HierarchyFormat.FLATTENED));
        var adapter = new TreeGridSearchAdapter<>(tree, item -> item, SearchGridOptions.defaults(),
                filter -> { }, key -> { }, match -> List.of("root", "folder", "leaf"));
        var result = adapter.reveal(match("leaf", List.of("root", "folder")), null, "user", () -> true);

        assertTrue(result.toCompletableFuture().join());
        assertTrue(tree.isExpanded("root"));
        assertTrue(tree.isExpanded("folder"));
        assertEquals("leaf", tree.asSingleSelect().getValue());
        adapter.close();
    }

    @Test
    void whenCloseFilteredAdapterThenClearOnlySearchFilterAndRejectReveal() {
        Grid<String> grid = new Grid<>();
        List<SearchVisibility<String>> filters = new ArrayList<>();
        var adapter = new GridSearchAdapter<>(grid, item -> item, SearchGridOptions.defaults(),
                filters::add, key -> { });
        var match = match("leaf", List.of());
        adapter.applyState(state("user", List.of(match), 0, false));
        adapter.close();
        adapter.close();

        assertEquals(2, filters.size());
        assertFalse(filters.getLast().filtered());
        assertFalse(adapter.reveal(match, null, "user", () -> true).toCompletableFuture().join());
    }

    private static SearchState<String, String> state(String query,
            List<SearchMatch<String, String>> matches, int index, boolean pending) {
        return new SearchState<>(query, matches, index, -1,
                SearchNavigationMode.ITEM, pending, null);
    }

    private static SearchMatch<String, String> match(String key, List<String> ancestors) {
        return new SearchMatch<>(key, key, List.of(new FieldMatch("body", "Body",
                SearchField.Kind.CONTENT, "editor", 0, 4)), ancestors);
    }
}
