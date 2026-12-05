package org.pacos.base.component.search;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class FieldMatchTest {
    @Test
    void whenRangeIsUnknownThenAcceptBothNegativeOffsets() {
        var match = new FieldMatch("name", "Name", SearchField.Kind.ROW, null, -1, -1);
        assertEquals(-1, match.start());
        assertEquals(-1, match.end());
    }

    @Test
    void whenRangeIsValidThenPreserveOffsets() {
        var match = new FieldMatch("body", null, SearchField.Kind.CONTENT, "editor", 0, 3);
        assertEquals(0, match.start());
        assertEquals(3, match.end());
        assertEquals("editor", match.revealKey());
    }

    @Test
    void whenRangeIsInvalidThenRejectMatch() {
        assertThrows(IllegalArgumentException.class, () -> new FieldMatch("key", null, SearchField.Kind.ROW, null, -1, 2));
        assertThrows(IllegalArgumentException.class, () -> new FieldMatch("key", null, SearchField.Kind.ROW, null, 0, -1));
        assertThrows(IllegalArgumentException.class, () -> new FieldMatch("key", null, SearchField.Kind.ROW, null, 2, 2));
        assertThrows(IllegalArgumentException.class, () -> new FieldMatch("key", null, SearchField.Kind.ROW, null, 3, 2));
    }

    @Test
    void whenRequiredMetadataIsNullThenRejectMatch() {
        assertThrows(NullPointerException.class, () -> new FieldMatch(null, null, SearchField.Kind.ROW, null, 0, 1));
        assertThrows(NullPointerException.class, () -> new FieldMatch("key", null, null, null, 0, 1));
    }
}
