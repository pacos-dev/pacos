package org.pacos.theme;

import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.Image;
import com.vaadin.flow.component.html.Span;

/**
 * Theme-aware PacOS brand with a shared scale for the emblem, wordmark and tagline.
 */
public class PacosBrand extends Div {

    private static final int DEFAULT_SIZE = 64;

    public PacosBrand() {
        this(DEFAULT_SIZE);
    }

    /**
     * Creates the brand using the emblem size as the scale for the entire composition.
     *
     * @param size emblem size in CSS pixels
     */
    public PacosBrand(int size) {
        addClassName("pacos-brand");
        setBrandSize(size);

        Image ring = new Image("/img/ring.png", "");
        ring.addClassName("pacos-brand-ring");

        Div content = new Div();
        content.addClassName("pacos-brand-content");

        Div name = new Div();
        name.addClassName("pacos-brand-name");
        Span pac = new Span("Pac");
        pac.addClassName("pacos-brand-pac");
        Span os = new Span("OS");
        os.addClassName("pacos-brand-os");
        name.add(pac, os);

        Span tagline = new Span("Web-based Operating System");
        tagline.addClassName("pacos-brand-tagline");
        content.add(name, tagline);
        add(ring, content);
    }

    /**
     * Scales all parts of the brand proportionally.
     *
     * @param size positive emblem size in CSS pixels
     */
    public final void setBrandSize(int size) {
        if (size <= 0) {
            throw new IllegalArgumentException("Brand size must be positive");
        }
        getStyle().set("--pacos-brand-size", size + "px");
    }
}
