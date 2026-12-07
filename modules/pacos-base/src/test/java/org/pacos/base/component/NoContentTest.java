package org.pacos.base.component;

import com.vaadin.flow.component.html.Image;
import com.vaadin.flow.component.html.Span;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NoContentTest {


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
