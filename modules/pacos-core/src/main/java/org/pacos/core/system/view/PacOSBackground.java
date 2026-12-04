package org.pacos.core.system.view;

import org.pacos.base.utils.component.DivUtils;
import org.pacos.base.utils.component.SpanUtils;

import org.pacos.theme.AppearanceSelector;
import com.vaadin.flow.component.html.Anchor;
import com.vaadin.flow.component.html.Div;
import org.pacos.theme.PacosBrand;

public class PacOSBackground extends Div {

    private final DivUtils window;
    private final DivUtils footer;

    public PacOSBackground() {
        setClassName("welcome-background");

        final DivUtils center = DivUtils.ofClass("center");
        final DivUtils centerContent = DivUtils.ofClass("login-content");
        this.window = DivUtils.ofClass("window");

        add(center);
        center.add(centerContent);
        centerContent.add(new PacosBrand(72));

        centerContent.add(window);
        footer = DivUtils.ofClass("footer")
                .withComponents(new SpanUtils("Powered by"))
                .withComponents(new Anchor("https://pacos.dev","pacos.dev"))
                .withComponents(SpanUtils.ofClass("point"))
                .withComponents(new SpanUtils("2026"));
        centerContent.add(footer);
        footer.addComponentAsFirst(new AppearanceSelector(this));


    }


    public DivUtils getFooter() {
        return footer;
    }

    public DivUtils getWindow() {
        return window;
    }
}
