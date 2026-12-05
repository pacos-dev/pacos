package org.pacos.theme;

import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.Image;
import com.vaadin.flow.component.html.Span;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PacosBrandTest {

    @Test
    void whenCreatedWithDefaultSizeThenRenderBrandStructure() {
        var brand = new PacosBrand();
        assertTrue(brand.hasClassName("pacos-brand"));
        assertEquals("64px", brand.getStyle().get("--pacos-brand-size"));
        var ring = (Image) brand.getComponentAt(0);
        assertEquals("/img/ring.png", ring.getSrc());
        assertTrue(ring.hasClassName("pacos-brand-ring"));
        var content = (Div) brand.getComponentAt(1);
        assertTrue(content.hasClassName("pacos-brand-content"));
        var name = (Div) content.getComponentAt(0);
        assertTrue(name.hasClassName("pacos-brand-name"));
        assertEquals("Pac", ((Span) name.getComponentAt(0)).getText());
        assertEquals("OS", ((Span) name.getComponentAt(1)).getText());
        assertEquals("Web-based Operating System", ((Span) content.getComponentAt(1)).getText());
    }

    @Test
    void whenBrandResizedThenUpdateSharedScale() {
        var brand = new PacosBrand(32);
        assertEquals("32px", brand.getStyle().get("--pacos-brand-size"));
        brand.setBrandSize(96);
        assertEquals("96px", brand.getStyle().get("--pacos-brand-size"));
    }

    @Test
    void whenSizeIsNotPositiveThenRejectWithoutChangingScale() {
        var brand = new PacosBrand(48);
        assertThrows(IllegalArgumentException.class, () -> brand.setBrandSize(0));
        assertThrows(IllegalArgumentException.class, () -> brand.setBrandSize(-1));
        assertEquals("48px", brand.getStyle().get("--pacos-brand-size"));
    }
}
