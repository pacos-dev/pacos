package org.pacos.common.view.search;

import java.util.List;
import java.util.Set;

import com.vaadin.flow.data.provider.ListDataProvider;
import com.vaadin.flow.data.provider.Query;
import com.vaadin.flow.function.SerializablePredicate;
import org.junit.jupiter.api.Test;

import org.pacos.base.component.search.SearchVisibility;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

class InMemorySearchFilterTest {

    private final ListDataProvider<String> provider = new ListDataProvider<>(List.of("a", "b", "c"));
    private final InMemorySearchFilter<String, String> filter = new InMemorySearchFilter<>(provider, item -> item);

    @Test
    void whenSearchThenCombineWithBusinessFilterAndRestoreItOnClear() {
        SerializablePredicate<String> business = row -> !row.equals("c");
        provider.setFilter(business);
        filter.accept(new SearchVisibility<>(true, Set.of("b", "c")));

        assertEquals(List.of("b"), visible());
        filter.accept(new SearchVisibility<>(true, Set.of("a")));
        assertEquals(List.of("a"), visible());
        filter.accept(SearchVisibility.unrestricted());
        assertSame(business, provider.getFilter());
        assertEquals(List.of("a", "b"), visible());
    }

    @Test
    void whenSearchIsEmptyThenHideAllRows() {
        filter.accept(new SearchVisibility<>(true, Set.of()));
        assertEquals(List.of(), visible());
        filter.accept(SearchVisibility.unrestricted());
        assertEquals(List.of("a", "b", "c"), visible());
    }

    @Test
    void whenConsumerReplacesFilterThenClearDoesNotOverwriteIt() {
        filter.accept(new SearchVisibility<>(true, Set.of("a")));
        SerializablePredicate<String> replacement = row -> row.equals("b");
        provider.setFilter(replacement);
        filter.accept(SearchVisibility.unrestricted());

        assertSame(replacement, provider.getFilter());
        assertEquals(List.of("b"), visible());
    }

    @Test
    void whenConsumerAddsFilterThenClearNeutralizesOnlySearchRestriction() {
        filter.accept(new SearchVisibility<>(true, Set.of("a")));
        provider.addFilter(row -> !row.equals("c"));
        filter.accept(SearchVisibility.unrestricted());

        assertEquals(List.of("a", "b"), visible());
    }

    private List<String> visible() {
        return provider.fetch(new Query<>()).toList();
    }
}
