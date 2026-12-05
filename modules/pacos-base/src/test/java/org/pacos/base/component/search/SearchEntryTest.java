package org.pacos.base.component.search;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class SearchEntryTest {
    private final SearchField field = new SearchField("name", null, "value", SearchField.Kind.ROW, null);

    @Test
    void whenEntryCreatedThenCopyFieldsAndPreserveIdentity() {
        var fields = new ArrayList<>(List.of(field));
        var entry = new SearchEntry<>("id", "item", fields);
        fields.clear();

        assertEquals("id", entry.key());
        assertEquals("item", entry.item());
        assertEquals(List.of(field), entry.fields());
        var entryFields = entry.fields();
        assertThrows(UnsupportedOperationException.class, entryFields::clear);
    }

    @Test
    void whenFieldKeysAreDuplicatedThenRejectEntry() {
        var duplicate = new SearchField("name", null, "other", SearchField.Kind.CONTENT, null);
        var fields = List.of(field, duplicate);
        assertThrows(IllegalArgumentException.class, () -> new SearchEntry<>("id", "item", fields));
    }

    @Test
    void whenRequiredEntryDataIsNullThenRejectEntry() {
        var fields = List.of(field);
        assertThrows(NullPointerException.class, () -> new SearchEntry<>(null, "item", fields));
        assertThrows(NullPointerException.class, () -> new SearchEntry<>("id", null, fields));
        assertThrows(NullPointerException.class, () -> new SearchEntry<>("id", "item", null));
    }
}
