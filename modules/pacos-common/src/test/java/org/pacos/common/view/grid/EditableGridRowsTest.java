package org.pacos.common.view.grid;

import java.util.List;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

class EditableGridRowsTest {

    @Test
    void whenAddEqualValuesWithDifferentKeysThenKeepBothRows() {
        EditableGridRows<Row, Integer> rows = new EditableGridRows<>(Row::id);
        Row first = new Row(1, "");
        Row second = new Row(2, "");

        rows.add(first);
        rows.add(second);

        assertEquals(List.of(first, second), rows.snapshot());
        assertSame(first, rows.remove(1));
        assertEquals(List.of(second), rows.snapshot());
    }

    @Test
    void whenReplaceWithDuplicateKeysThenKeepPreviousRows() {
        EditableGridRows<Row, Integer> rows = new EditableGridRows<>(Row::id);
        Row original = new Row(1, "original");
        rows.add(original);
        List<Row> invalid = List.of(new Row(2, "one"), new Row(2, "two"));

        assertThrows(IllegalArgumentException.class, () -> rows.replace(invalid));
        assertEquals(List.of(original), rows.snapshot());
    }

    @Test
    void whenAddDuplicateKeyThenRejectWithoutReplacingExistingRow() {
        EditableGridRows<Row, Integer> rows = new EditableGridRows<>(Row::id);
        Row original = new Row(1, "original");
        Row replacement = new Row(1, "replacement");
        rows.add(original);

        assertThrows(IllegalArgumentException.class, () -> rows.add(replacement));
        assertSame(original, rows.find(1));
    }

    @Test
    void whenAppendContainsDuplicateThenKeepOriginalRows() {
        EditableGridRows<Row, Integer> rows = new EditableGridRows<>(Row::id);
        Row original = new Row(1, "original");
        rows.add(original);
        List<Row> incoming = List.of(new Row(2, "new"), new Row(1, "duplicate"));

        assertThrows(IllegalArgumentException.class, () -> rows.append(incoming));
        assertEquals(List.of(original), rows.snapshot());
    }

    @Test
    void whenAppendDistinctRowsThenPreserveOrder() {
        EditableGridRows<Row, Integer> rows = new EditableGridRows<>(Row::id);
        Row first = new Row(1, "");
        Row second = new Row(2, "");
        Row third = new Row(3, "");
        rows.add(first);

        rows.append(List.of(second, third));

        assertEquals(List.of(first, second, third), rows.snapshot());
    }

    private record Row(int id, String value) {
    }
}
