package org.pacos.theme;

import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.html.Div;

/** Selects a browser-local appearance shared across PacOS screens, including after refresh. */
public class AppearanceSelector extends Div {

    private static final String STORAGE_KEY = "pacos-login-theme";
    private static final String APPLY_PREFERENCE = """
            const key = $0;
            const requested = $1;
            const selector = $2;
            const options = ['system', 'light', 'dark'];
            let stored = document.documentElement.dataset.pacosAppearance;
            try { stored = localStorage.getItem(key) || stored; } catch (e) {}
            const current = options.includes(stored) ? stored : 'system';
            const preference = requested === 'next'
                ? options[(options.indexOf(current) + 1) % options.length]
                : options.includes(requested) ? requested : current;
            if (requested) {
                try { localStorage.setItem(key, preference); } catch (e) {}
            }
            const colorScheme = preference === 'system' ? 'light dark' : preference;
            document.documentElement.dataset.pacosAppearance = preference;
            document.documentElement.style.colorScheme = colorScheme;
            this.style.colorScheme = colorScheme;
            const updateButtons = root => root.querySelectorAll('[data-login-theme]').forEach(button =>
                button.setAttribute('aria-pressed', String(button.dataset.loginTheme === preference)));
            document.querySelectorAll('.theme-selector').forEach(updateButtons);
            if (selector) updateButtons(selector);
            """;

    public AppearanceSelector(Component target) {
        addClassName("theme-selector");
        getElement().setAttribute("role", "group");
        getElement().setAttribute("aria-label", "Appearance");
        Component localTarget = target instanceof UI ? null : target;
        addOption(localTarget, PacosSvgIcon.SUN, "light", "Light mode");
        addOption(localTarget, PacosSvgIcon.APPEARANCE, "system", "System default");
        addOption(localTarget, PacosSvgIcon.MOON, "dark", "Dark mode");

        addAttachListener(event -> applyPreference(localTarget, ""));
    }

    /** Applies the stored preference, defaulting to the operating system appearance. */
    public static void restore(Component target) {
        select(target, "");
    }

    /** Applies and stores a browser appearance preference. */
    public static void select(Component target, String preference) {
        target.getElement().executeJs(APPLY_PREFERENCE, STORAGE_KEY, preference, null);
    }

    /** Cycles through System, Light and Dark and stores the resulting preference. */
    public static void cycle(Component target) {
        select(target, "next");
    }

    private void applyPreference(Component target, String preference) {
        // Preserved components move to a new UI after a browser refresh.
        Component currentTarget = target == null ? getUI().orElseThrow() : target;
        currentTarget.getElement().executeJs(APPLY_PREFERENCE, STORAGE_KEY, preference, getElement());
    }

    private void addOption(Component target, PacosSvgIcon icon, String preference, String label) {
        Button button = new Button(icon.create());
        button.addThemeName("appearance-option");
        button.getElement().setAttribute("aria-label", label);
        button.getElement().setAttribute("title", label);
        button.getElement().setAttribute("data-login-theme", preference);
        button.addClickListener(event -> applyPreference(target, preference));
        add(button);
    }
}
