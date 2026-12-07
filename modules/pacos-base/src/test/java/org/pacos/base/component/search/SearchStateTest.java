package org.pacos.base.component.search;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

class SearchStateTest {

    private final FieldMatch first = new FieldMatch("name", "Name", SearchField.Kind.ROW, null, 0, 1);
    private final FieldMatch second = new FieldMatch("body", "Body", SearchField.Kind.CONTENT, null, 2, 3);
    private final List<SearchMatch<String, Integer>> matches = List.of(
            new SearchMatch<>(1, "first", List.of(first, second)),
            new SearchMatch<>(2, "second", List.of(first)));

    @Test
    void whenNoMatchIsActiveThenReturnZeroAndNoSelection() {
        var state = new SearchState<String, Integer>("query", List.of(), -1, -1,
                SearchNavigationMode.ITEM, false, null);

        assertNull(state.activeMatch());
        assertNull(state.activeOccurrence());
        assertEquals(0, state.resultCount());
        assertEquals(0, state.resultNumber());
    }

    @Test
    void whenNavigatingItemsThenCountRows() {
        var state = new SearchState<>("query", matches, 1, -1,
                SearchNavigationMode.ITEM, false, null);

        assertSame(matches.get(1), state.activeMatch());
        assertNull(state.activeOccurrence());
        assertEquals(2, state.resultCount());
        assertEquals(2, state.resultNumber());
    }

    @Test
    void whenNavigatingOccurrencesThenCountFieldsAcrossRows() {
        var state = new SearchState<>("query", matches, 1, 0,
                SearchNavigationMode.OCCURRENCE, false, null);

        assertSame(first, state.activeOccurrence());
        assertEquals(3, state.resultCount());
        assertEquals(3, state.resultNumber());
    }

    @Test
    void whenSecondOccurrenceIsActiveThenReturnItsFieldAndOrdinal() {
        var state = new SearchState<>("query", matches, 0, 1,
                SearchNavigationMode.OCCURRENCE, false, null);

        assertSame(second, state.activeOccurrence());
        assertEquals(2, state.resultNumber());
    }

    @Test
    void whenStateCreatedThenRetainImmutableMatchSnapshot() {
        var source = new ArrayList<>(matches);
        var state = new SearchState<>("query", source, 0, 0,
                SearchNavigationMode.OCCURRENCE, false, null);

        source.clear();

        assertEquals(2, state.matches().size());
        var immutableMatches = state.matches();
        assertThrows(UnsupportedOperationException.class, immutableMatches::clear);
    }
}
