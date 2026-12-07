package org.pacos.common.view.search;

import java.util.ArrayList;
import java.util.List;

import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.html.Span;
import org.junit.jupiter.api.Test;
import org.pacos.base.component.search.SearchField;
import org.pacos.base.component.search.SearchGridOptions;
import org.pacos.base.component.search.SearchScope;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SearchBindingTest {

    private final Grid<String> grid = new Grid<>();
    private final InMemorySearchProvider<String, String> provider = InMemorySearchProvider.flat(
            () -> List.of("user", "account"), value -> value,
            value -> List.of(new SearchField("name", "Name", value, SearchField.Kind.ROW, null)),
            value -> List.of());
    private final SearchBinding<String, String> binding = SearchBinding.grid(grid, value -> value,
            provider, SearchScope.all(), SearchGridOptions.defaults(), visibility -> { }, Runnable::run);

    @Test
    void whenSetQueryThenSearchAndSelectMatchingRow() {
        binding.bar().setQuery("user");

        assertEquals(1, binding.state().resultCount());
        assertEquals("user", grid.asSingleSelect().getValue());
        Span label = binding.decorateLabel(new Span("user"), "user", "name", true);
        assertTrue(label.getChildren().findFirst().orElseThrow().getElement()
                .getClassList().contains("pacos-search-match"));
        binding.close();
    }

    @Test
    void whenClearQueryThenRemoveResultsAndDecoration() {
        binding.bar().setQuery("user");
        binding.bar().setQuery("");

        assertEquals(0, binding.state().resultCount());
        assertEquals(0, binding.decorateLabel(new Span("user"), "user", "name", true).getChildren().count());
        binding.close();
    }

    @Test
    void whenQueryChangesOnSameRowThenPublishCompletedStatesIndependentlyOfSelection() {
        List<String> queries = new ArrayList<>();
        binding.setStateListener(state -> {
            if (!state.pending()) {
                queries.add(state.query());
            }
        });
        binding.bar().setQuery("us");
        binding.bar().setQuery("use");
        binding.bar().setQuery("us");
        binding.bar().setQuery("");

        assertEquals(List.of("us", "use", "us", ""), queries);
        binding.close();
    }

    @Test
    void whenCloseThenDisableSearchAndIgnoreNewQuery() {
        binding.bar().setQuery("user");
        binding.close();
        binding.close();
        binding.bar().setQuery("account");

        assertEquals(0, binding.state().resultCount());
        assertFalse(binding.state().pending());
    }
}
