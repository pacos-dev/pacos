package org.pacos.common.view.search;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.pacos.base.component.search.SearchEntry;
import org.pacos.base.component.search.FieldMatch;
import org.pacos.base.component.search.SearchField;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LiteralSearchMatcherTest {

    private final SearchEntry<String, Integer> entry = new SearchEntry<>(1, "row", List.of(
            new SearchField("title", "Title", "User", SearchField.Kind.ROW, null),
            new SearchField("body", "Body", "user USER user", SearchField.Kind.CONTENT, "body"),
            new SearchField("missing", "Missing", null, SearchField.Kind.CONTENT, null)));

    @Test
    void whenMatchThenSeparateRowAndContentOccurrences() {
        var match = LiteralSearchMatcher.match(entry, " user ", true).orElseThrow();

        assertTrue(match.hasRowMatch());
        assertEquals(3, match.contentMatchCount());
        assertEquals(4, match.fields().size());
        assertEquals(5, match.fields().get(2).start());
        assertEquals("body", match.fields().get(2).revealKey());
    }

    @Test
    void whenMatchWithoutContentThenOnlyRowIsMatched() {
        var match = LiteralSearchMatcher.match(entry, "user", false).orElseThrow();

        assertEquals(1, match.fields().size());
        assertEquals(0, match.contentMatchCount());
    }

    @Test
    void whenMatchContentOnlyThenRowIsNotHighlighted() {
        var content = new SearchEntry<>(1, "row", List.of(entry.fields().get(1)));
        assertFalse(LiteralSearchMatcher.match(content, "user", true).orElseThrow().hasRowMatch());
    }

    @Test
    void whenMatchBlankOrMissingThenReturnEmpty() {
        assertTrue(LiteralSearchMatcher.match(entry, null, true).isEmpty());
        assertTrue(LiteralSearchMatcher.match(entry, " ", true).isEmpty());
        assertTrue(LiteralSearchMatcher.match(entry, "missing", true).isEmpty());
    }

    @Test
    void whenMatchOverlappingTextThenReturnNonOverlappingRanges() {
        var repeated = new SearchEntry<>(1, "row", List.of(
                new SearchField("text", null, "aaaaa", SearchField.Kind.ROW, null)));
        var matches = LiteralSearchMatcher.match(repeated, "aa", true).orElseThrow().fields();

        assertEquals(List.of(0, 2), matches.stream().map(FieldMatch::start).toList());
        assertEquals(List.of(2, 4), matches.stream().map(FieldMatch::end).toList());
    }
}
