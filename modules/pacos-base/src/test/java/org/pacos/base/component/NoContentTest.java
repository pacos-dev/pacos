package org.pacos.base.component;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

import com.vaadin.flow.component.html.Image;
import com.vaadin.flow.component.html.Span;

class NoContentTest {
    @Test
    void whenCreateThenNoException() {
        assertDoesNotThrow(() -> new NoContent("line1", "line2")
                .width(100)
                .position(10, 20)
                .add(new Span()));
    }

    @Test
    void whenCreateWithDefaultConstructorThenNoException() {
        assertDoesNotThrow((Executable) NoContent::new);
    }

    @Test
    void whenCreateWithIllustrationThenDisplayImageAndGuidance() {
        Image image = new Image("/example.png", "");
        NoContent content = new NoContent(image, "Title", "Description");

        assertTrue(content.hasClassName("no-content-illustrated"));
        assertSame(image, content.getChildren().toList().get(0));
        assertEquals("Title", ((Span) content.getChildren().toList().get(1)).getText());
        assertEquals("Description", ((Span) content.getChildren().toList().get(2)).getText());
    }
}
