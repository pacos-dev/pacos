package org.pacos.core.system.view;

import org.pacos.base.utils.component.DivUtils;
import org.pacos.base.utils.component.SpanUtils;

import com.vaadin.flow.component.Unit;
import com.vaadin.flow.component.button.Button;
import org.pacos.theme.PacosSvgIcon;
import com.vaadin.flow.component.html.Anchor;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.Image;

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
        Image image = new Image("/img/logo.png", "logo");
        image.setWidth(230, Unit.PIXELS);
        image.getStyle().set("margin-bottom", "10px");
        image.getStyle().set("margin-left", "80px");
        centerContent.add(image);

        centerContent.add(window);
        footer = DivUtils.ofClass("footer")
                .withComponents(new SpanUtils("Powered by"))
                .withComponents(new Anchor("https://pacos.dev","pacos.dev"))
                .withComponents(SpanUtils.ofClass("point"))
                .withComponents(new SpanUtils("2026"));
        centerContent.add(footer);
        addThemeSelector();


    }

    private void addThemeSelector() {
        Div selector = new Div();
        selector.addClassName("theme-selector");
        Button light = new Button(PacosSvgIcon.SUN.create());
        Button system = new Button(PacosSvgIcon.APPEARANCE.create());
        Button dark = new Button(PacosSvgIcon.MOON.create());
        Button[] buttons = {light, system, dark};
        String[] preferences = {"light", "system", "dark"};
        for (int i = 0; i < buttons.length; i++) {
            Button button = buttons[i];
            String preference = preferences[i];
            button.getElement().setAttribute("aria-label", preference + " appearance");
            button.getElement().setAttribute("title", preference + " appearance");
            button.getElement().setAttribute("data-login-theme", preference);
            selector.add(button);
            button.addClickListener(event -> selector.getElement().executeJs("""
                    try { localStorage.setItem('pacos-login-theme', $0); } catch (e) {}
                    this.applyLoginTheme($0);
                    """, preference));
        }
        footer.addComponentAsFirst(selector);
        getElement().executeJs("""
                const selector = $0;
                selector.applyLoginTheme = preference => {
                    const scheme = preference === 'system' ? 'light dark' : preference;
                    document.body.style.colorScheme = scheme;
                    let node = this;
                    while (node && node !== document.body) {
                        if (node.style.colorScheme) node.style.colorScheme = scheme;
                        node = node.parentElement;
                    }
                    this.style.colorScheme = scheme;
                    selector.querySelectorAll('[data-login-theme]').forEach(button =>
                        button.setAttribute('aria-pressed', String(button.dataset.loginTheme === preference)));
                };
                let preference = 'system';
                try { preference = localStorage.getItem('pacos-login-theme') || 'system'; } catch (e) {}
                if (!['light', 'dark', 'system'].includes(preference)) preference = 'system';
                selector.applyLoginTheme(preference);
                """, selector.getElement());
    }

    public DivUtils getFooter() {
        return footer;
    }

    public DivUtils getWindow() {
        return window;
    }
}
