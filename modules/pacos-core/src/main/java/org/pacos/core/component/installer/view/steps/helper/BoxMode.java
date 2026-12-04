package org.pacos.core.component.installer.view.steps.helper;

import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.Image;
import com.vaadin.flow.component.html.Span;
import org.pacos.theme.PacosSvgIcon;

public class BoxMode extends Div {
    public BoxMode() {
        setClassName("mode");
        getElement().setAttribute("role", "button");
        getElement().setAttribute("tabindex", "0");
        getElement().setAttribute("aria-pressed", "false");
        getElement().addEventListener("keydown", event -> getElement().callJsFunction("click"))
                .setFilter("event.key === \"Enter\" || event.key === \" \"");
    }

    public void setImage(String image) {
        Image illustration = new Image(image, "");
        illustration.addClassName("mode-illustration");
        add(illustration);
    }

    public void setIcon(PacosSvgIcon icon) {
        var svg = icon.create();
        svg.addClassName("mode-icon");
        add(svg);
    }

    public void setSelected(boolean selected) {
        if (selected) {
            addClassName("active");
        } else {
            removeClassName("active");
        }
        getElement().setAttribute("aria-pressed", Boolean.toString(selected));
    }

    public void addListItem(String value) {
        Span span = new Span(value);
        span.setClassName("mode-value");
        add(span);
    }

    public void addTitle(String text) {
        Span span = new Span(text);
        span.setClassName("mode-title");
        add(span);
    }
}
