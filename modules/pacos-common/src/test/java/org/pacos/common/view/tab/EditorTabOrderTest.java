package org.pacos.common.view.tab;

import java.util.List;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class EditorTabOrderTest {

    @Test
    void whenMoveInBothDirectionsThenPreserveOtherKeys() {
        List<String> order = List.of("a", "b", "c");

        assertEquals(List.of("b", "c", "a"), EditorTabOrder.move(order, "a", "c"));
        assertEquals(List.of("c", "a", "b"), EditorTabOrder.move(order, "c", "a"));
    }

    @Test
    void whenMoveUnknownKeyThenKeepOrder() {
        List<String> order = List.of("a", "b");

        assertEquals(order, EditorTabOrder.move(order, "a", "missing"));
    }

    @Test
    void whenCloseLeftOrRightThenExcludeAnchor() {
        List<String> order = List.of("a", "b", "c");

        assertEquals(List.of("a"), EditorTabOrder.left(order, "b"));
        assertEquals(List.of("c"), EditorTabOrder.right(order, "b"));
        assertEquals(List.of(), EditorTabOrder.left(order, "missing"));
    }

    @Test
    void whenCloseSelectedThenPreferRightNeighbour() {
        assertEquals("c", EditorTabOrder.selectionAfterClose(
                List.of("a", "b", "c"), List.of("a", "c"), "b"));
        assertEquals("a", EditorTabOrder.selectionAfterClose(
                List.of("a", "b"), List.of("a"), "b"));
    }

    @Test
    void whenCloseBackgroundThenKeepSelection() {
        assertEquals("b", EditorTabOrder.selectionAfterClose(
                List.of("a", "b"), List.of("b"), "b"));
        assertNull(EditorTabOrder.selectionAfterClose(List.of("a"), List.of(), "a"));
    }
}
