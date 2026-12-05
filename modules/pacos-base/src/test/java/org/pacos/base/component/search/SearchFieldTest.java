package org.pacos.base.component.search;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class SearchFieldTest {
    @Test
    void whenFieldHasOptionalMetadataMissingThenAcceptField() {
        var field = new SearchField("name", null, null, SearchField.Kind.ROW, null);
        assertEquals("name", field.key());
        assertEquals(SearchField.Kind.ROW, field.kind());
        assertNull(field.value());
    }

    @Test
    void whenFieldKeyIsBlankThenRejectField() {
        assertThrows(IllegalArgumentException.class, () -> new SearchField(" ", null, null, SearchField.Kind.ROW, null));
    }

    @Test
    void whenRequiredMetadataIsNullThenRejectField() {
        assertThrows(NullPointerException.class, () -> new SearchField(null, null, null, SearchField.Kind.ROW, null));
        assertThrows(NullPointerException.class, () -> new SearchField("key", null, null, null, null));
    }
}
