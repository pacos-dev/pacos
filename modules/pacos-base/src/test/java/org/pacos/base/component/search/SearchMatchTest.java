package org.pacos.base.component.search;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SearchMatchTest {
    private final FieldMatch row = new FieldMatch("name", null, SearchField.Kind.ROW, null, 0, 1);
    private final FieldMatch content = new FieldMatch("body", null, SearchField.Kind.CONTENT, null, 0, 1);

    @Test
    void whenMatchContainsRowAndContentThenCountOnlyContentOccurrences() {
        var match = new SearchMatch<>("id", "item", List.of(row, content, content));
        assertTrue(match.hasRowMatch());
        assertEquals(2L, match.contentMatchCount());
        assertTrue(match.ancestorKeys().isEmpty());
    }

    @Test
    void whenMatchContainsOnlyContentThenDoNotReportRowMatch() {
        var match = new SearchMatch<>("id", "item", List.of(content));
        assertFalse(match.hasRowMatch());
        assertEquals(1L, match.contentMatchCount());
    }

    @Test
    void whenMatchCreatedThenCopyFieldsAndAncestorPath() {
        var fields = new ArrayList<>(List.of(row));
        var ancestors = new ArrayList<>(List.of("root", "parent"));
        var match = new SearchMatch<>("id", "item", fields, ancestors);
        fields.clear();
        ancestors.clear();

        assertEquals(List.of(row), match.fields());
        assertEquals(List.of("root", "parent"), match.ancestorKeys());
        assertEquals(0L, match.contentMatchCount());
    }

    @Test
    void whenMatchHasNoOccurrencesThenRejectMatch() {
        List<FieldMatch> fields = List.of();
        assertThrows(IllegalArgumentException.class, () -> new SearchMatch<>("id", "item", fields));
    }

    @Test
    void whenAncestorPathContainsDuplicatesOrMatchedKeyThenRejectMatch() {
        var fields = List.of(row);
        var duplicatePath = List.of("root", "root");
        var selfPath = List.of("root", "id");
        assertThrows(IllegalArgumentException.class, () -> new SearchMatch<>("id", "item", fields, duplicatePath));
        assertThrows(IllegalArgumentException.class, () -> new SearchMatch<>("id", "item", fields, selfPath));
    }

    @Test
    void whenRequiredMatchDataIsNullThenRejectMatch() {
        var fields = List.of(row);
        assertThrows(NullPointerException.class, () -> new SearchMatch<>(null, "item", fields));
        assertThrows(NullPointerException.class, () -> new SearchMatch<>("id", null, fields));
        assertThrows(NullPointerException.class, () -> new SearchMatch<>("id", "item", null));
        assertThrows(NullPointerException.class, () -> new SearchMatch<>("id", "item", fields, null));
    }
}
