package org.pacos.base.component;

import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.Text;
import com.vaadin.flow.component.Unit;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.Image;
import com.vaadin.flow.component.html.Span;
import org.pacos.base.utils.component.DivUtils;
import org.pacos.base.utils.component.ImageUtils;

public class NoContent extends Div {

    /**
     * @deprecated replaced by {@link #NoContent(Image, String, String)}
     */
    @SuppressWarnings("java:S1133")
    @Deprecated(since = "3.7.0", forRemoval = true)
    public NoContent() {

    }
    /**
     * @deprecated replaced by {@link #NoContent(Image, String, String)}
     */
    @SuppressWarnings("java:S1133")
    @Deprecated(since = "3.7.0", forRemoval = true)
    public NoContent(String line1, String line2) {
        addClassName("no-content");
        addClassName("tetiary");
        addClassName("no-select");
        add(new DivUtils().withComponents(
                        new ImageUtils("/img/icon/pencil.png"))
                .withStyle("margin", "auto")
                .withStyle("margin-bottom", "10px"));

        add(new Text(line1));
        add(new Text(line2));
    }

    /**
     * Creates a centered empty state with a custom illustration and guidance.
     *
     * @param illustration image displayed above the text
     * @param title empty state heading
     * @param description guidance for the user
     */
    public NoContent(Component illustration, String title, String description) {
        addClassName("no-content-illustrated");
        Span heading = new Span(title);
        heading.addClassName("no-content-illustrated-title");
        Span guidance = new Span(description);
        guidance.addClassName("no-content-illustrated-description");
        super.add(illustration, heading, guidance);
    }

    public NoContent position(int top, int bottom) {
        getStyle().set("margin-top", top + "px");
        getStyle().set("margin-bottom", bottom + "px");
        return this;
    }
    public NoContent paddingTop(int padding){
        getStyle().set("padding-top", padding + "px");
        return this;
    }
    public NoContent add(Component component) {
        super.add(component);
        return this;
    }

    public NoContent width(int i) {
        setWidth(i, Unit.PIXELS);
        return this;
    }
}

