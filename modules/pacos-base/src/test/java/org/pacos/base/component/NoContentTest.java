package org.pacos.base.component;

import com.vaadin.flow.component.Text;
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
    @Test
    @SuppressWarnings("removal")
    void whenCreateLegacyEmptyStateThenPreserveGuidanceAndCssContract() {
        var content = new NoContent("First", "Second");
        var children = content.getChildren().toList();

        assertTrue(content.hasClassName("no-content"));
        assertTrue(content.hasClassName("no-select"));
        assertEquals(3, children.size());
        assertEquals("First", ((Text) children.get(1)).getText());
        assertEquals("Second", ((Text) children.get(2)).getText());
    }

    @Test
    void whenConfigureEmptyStateThenApplyDimensionsAndReturnSameComponent() {
        var content = new NoContent(new Image("/example.png", ""), "Title", "Description");
        var extra = new Span("Action");

        assertSame(content, content.position(12, 24));
        assertSame(content, content.paddingTop(8));
        assertSame(content, content.width(240));
        assertSame(content, content.add(extra));
        assertEquals("12px", content.getStyle().get("margin-top"));
        assertEquals("24px", content.getStyle().get("margin-bottom"));
        assertEquals("8px", content.getStyle().get("padding-top"));
        assertEquals("240.0px", content.getWidth());
        assertSame(extra, content.getChildren().toList().getLast());
    }
}
