package org.pacos.theme;

import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.html.Div;

/** Selects the browser-local appearance on public PacOS screens. */
public class AppearanceSelector extends Div {

    public AppearanceSelector(Component target) {
        addClassName("theme-selector");
        addOption(PacosSvgIcon.SUN, "light", "Light mode");
        addOption(PacosSvgIcon.APPEARANCE, "system", "System default");
        addOption(PacosSvgIcon.MOON, "dark", "Dark mode");

        addAttachListener(event -> getElement().executeJs("""
                const selector = this;
                const target = $0;
                selector.applyLoginTheme = preference => {
                    target.style.colorScheme = preference === 'system' ? 'light dark' : preference;
                    selector.querySelectorAll('[data-login-theme]').forEach(button =>
                        button.setAttribute('aria-pressed', String(button.dataset.loginTheme === preference)));
                };
                let preference = 'system';
                try { preference = localStorage.getItem('pacos-login-theme') || 'system'; } catch (e) {}
                if (!['light', 'dark', 'system'].includes(preference)) preference = 'system';
                selector.applyLoginTheme(preference);
                """, target.getElement()));
    }

    private void addOption(PacosSvgIcon icon, String preference, String label) {
        Button button = new Button(icon.create());
        button.getElement().setAttribute("aria-label", label);
        button.getElement().setAttribute("title", label);
        button.getElement().setAttribute("data-login-theme", preference);
        button.addClickListener(event -> getElement().executeJs("""
                try { localStorage.setItem('pacos-login-theme', $0); } catch (e) {}
                this.applyLoginTheme($0);
                """, preference));
        add(button);
    }
}
