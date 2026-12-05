package org.pacos.core.system.view;

import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.Image;
import com.vaadin.flow.component.html.Span;
import org.junit.jupiter.api.Test;
import org.pacos.theme.PacosBrand;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PacosBrandTest {

    @Test
    void whenCreateBrandThenRenderEmblemAndWordmark() {
        PacosBrand brand = new PacosBrand();
        Image ring = (Image) brand.getChildren().findFirst().orElseThrow();
        Div content = (Div) brand.getChildren().skip(1).findFirst().orElseThrow();
        Div name = (Div) content.getChildren().findFirst().orElseThrow();

        assertTrue(brand.hasClassName("pacos-brand"));
        assertEquals("/img/ring.png", ring.getSrc());
        assertEquals("Pac", ((Span) name.getChildren().findFirst().orElseThrow()).getText());
        assertEquals("OS", ((Span) name.getChildren().skip(1).findFirst().orElseThrow()).getText());
        assertEquals("Web-based Operating System", ((Span) content.getChildren().skip(1).findFirst().orElseThrow()).getText());
        assertEquals("64px", brand.getStyle().get("--pacos-brand-size"));
    }

    @Test
    void whenSetBrandSizeThenUpdateSharedScale() {
        PacosBrand brand = new PacosBrand(48);
        brand.setBrandSize(96);

        assertEquals("96px", brand.getStyle().get("--pacos-brand-size"));
    }

    @Test
    void whenSetInvalidBrandSizeThenRejectSize() {
        PacosBrand brand = new PacosBrand();

        assertThrows(IllegalArgumentException.class, () -> brand.setBrandSize(0));
        assertThrows(IllegalArgumentException.class, () -> new PacosBrand(-1));
    }
}
