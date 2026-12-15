package org.pacos.common.view.tab;

import com.vaadin.flow.component.html.Div;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EditorTabReorderingTest {

    @Test
    void whenHeadersShareParentThenAllowMove() {
        var first = header();
        var second = header();
        var strip = new Div(first, second);

        assertTrue(EditorTabReordering.canMove(first, second));
        assertEquals(2, strip.getChildren().count());
    }

    @Test
    void whenHeadersAreMissingIdenticalOrDetachedThenRejectMove() {
        var first = header();
        var second = header();

        assertFalse(EditorTabReordering.canMove(null, second));
        assertFalse(EditorTabReordering.canMove(first, null));
        assertFalse(EditorTabReordering.canMove(first, first));
        assertFalse(EditorTabReordering.canMove(first, second));
    }

    @Test
    void whenHeadersHaveDifferentParentsThenRejectMove() {
        var first = header();
        var second = header();
        new Div(first);
        new Div(second);

        assertFalse(EditorTabReordering.canMove(first, second));
    }

    @Test
    void whenMoveHeaderRightThenPreserveOtherHeaders() {
        var first = header();
        var second = header();
        var third = header();
        var strip = new Div(first, second, third);

        assertTrue(EditorTabReordering.move(first, 0, 2));

        assertEquals(second, strip.getChildren().toList().get(0));
        assertEquals(third, strip.getChildren().toList().get(1));
        assertEquals(first, strip.getChildren().toList().get(2));
    }

    @Test
    void whenMoveHeaderLeftThenPreserveOtherHeaders() {
        var first = header();
        var second = header();
        var third = header();
        var strip = new Div(first, second, third);

        assertTrue(EditorTabReordering.move(third, 2, 0));

        assertEquals(third, strip.getChildren().toList().get(0));
        assertEquals(first, strip.getChildren().toList().get(1));
        assertEquals(second, strip.getChildren().toList().get(2));
    }

    @Test
    void whenMoveDetachedHeaderThenRejectWithoutChangingOrder() {
        var first = header();
        var second = header();
        var strip = new Div(first, second);
        first.removeFromParent();

        assertFalse(EditorTabReordering.move(first, 0, 1));
        assertEquals(java.util.List.of(second), strip.getChildren().toList());
    }

    private EditorTabHeader header() {
        return new EditorTabHeader(null, () -> {});
    }
}
