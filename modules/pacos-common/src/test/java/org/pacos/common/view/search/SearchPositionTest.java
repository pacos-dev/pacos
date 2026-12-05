package org.pacos.common.view.search;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.pacos.base.component.search.FieldMatch;
import org.pacos.base.component.search.SearchField;
import org.pacos.base.component.search.SearchMatch;
import org.pacos.base.component.search.SearchNavigationMode;

import static org.junit.jupiter.api.Assertions.assertEquals;

class SearchPositionTest {

    private final FieldMatch first = new FieldMatch("body", "Body", SearchField.Kind.CONTENT, "editor", 0, 3);
    private final FieldMatch second = new FieldMatch("body", "Body", SearchField.Kind.CONTENT, "editor", 4, 7);
    private final List<SearchMatch<String, String>> matches = List.of(
            new SearchMatch<>("a", "first", List.of(first, second)),
            new SearchMatch<>("b", "second", List.of(first)));

    @Test
    void whenNoMatchesThenReturnEmptyPosition() {
        assertEquals(SearchPosition.EMPTY, SearchPosition.first(List.of(), SearchNavigationMode.ITEM));
        assertEquals(SearchPosition.EMPTY, SearchPosition.atRow(-1, SearchNavigationMode.OCCURRENCE));
        assertEquals(-1, SearchPosition.EMPTY.ordinal(matches, SearchNavigationMode.OCCURRENCE));
    }

    @Test
    void whenItemNavigationThenCountRowsAndPreserveRowOrdinal() {
        assertEquals(2, SearchPosition.count(matches, SearchNavigationMode.ITEM));
        assertEquals(new SearchPosition(0, -1), SearchPosition.first(matches, SearchNavigationMode.ITEM));
        var position = SearchPosition.fromOrdinal(matches, SearchNavigationMode.ITEM, 1);
        assertEquals(new SearchPosition(1, -1), position);
        assertEquals(1, position.ordinal(matches, SearchNavigationMode.ITEM));
    }

    @Test
    void whenOccurrenceNavigationThenConvertOrdinalsAcrossRows() {
        assertEquals(3, SearchPosition.count(matches, SearchNavigationMode.OCCURRENCE));
        assertEquals(new SearchPosition(0, 0), SearchPosition.first(matches, SearchNavigationMode.OCCURRENCE));
        assertEquals(new SearchPosition(0, 1), SearchPosition.fromOrdinal(matches, SearchNavigationMode.OCCURRENCE, 1));
        var position = SearchPosition.fromOrdinal(matches, SearchNavigationMode.OCCURRENCE, 2);
        assertEquals(new SearchPosition(1, 0), position);
        assertEquals(2, position.ordinal(matches, SearchNavigationMode.OCCURRENCE));
        assertEquals(SearchPosition.EMPTY, SearchPosition.fromOrdinal(matches, SearchNavigationMode.OCCURRENCE, 3));
    }

    @Test
    void whenRestoreMatchingOccurrenceThenPreserveOffsetDespiteLabelChange() {
        var occurrence = new FieldMatch("body", "Changed label", SearchField.Kind.CONTENT, "editor", 4, 7);
        assertEquals(new SearchPosition(0, 1),
                SearchPosition.restore(matches, SearchNavigationMode.OCCURRENCE, "a", occurrence));
    }

    @Test
    void whenRestoreMissingOccurrenceThenSelectFirstOccurrenceOfSameRow() {
        for (var occurrence : List.of(
                new FieldMatch("other", "Body", SearchField.Kind.CONTENT, "editor", 0, 3),
                new FieldMatch("body", "Body", SearchField.Kind.ROW, "editor", 0, 3),
                new FieldMatch("body", "Body", SearchField.Kind.CONTENT, "other", 0, 3),
                new FieldMatch("body", "Body", SearchField.Kind.CONTENT, "editor", 1, 3),
                new FieldMatch("body", "Body", SearchField.Kind.CONTENT, "editor", 0, 2))) {
            assertEquals(new SearchPosition(1, 0),
                    SearchPosition.restore(matches, SearchNavigationMode.OCCURRENCE, "b", occurrence));
        }
    }

    @Test
    void whenRestoreWithoutOccurrenceThenSelectRowAccordingToMode() {
        assertEquals(new SearchPosition(1, 0),
                SearchPosition.restore(matches, SearchNavigationMode.OCCURRENCE, "b", null));
        assertEquals(new SearchPosition(1, -1),
                SearchPosition.restore(matches, SearchNavigationMode.ITEM, "b", first));
    }

    @Test
    void whenRestoreMissingKeyThenSelectFirstAvailableResult() {
        assertEquals(new SearchPosition(0, 0),
                SearchPosition.restore(matches, SearchNavigationMode.OCCURRENCE, "missing", second));
        assertEquals(SearchPosition.EMPTY,
                SearchPosition.restore(List.<SearchMatch<String, String>>of(),
                        SearchNavigationMode.ITEM, "missing", null));
    }
}
