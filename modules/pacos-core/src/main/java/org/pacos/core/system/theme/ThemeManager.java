package org.pacos.core.system.theme;

import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.button.Button;
import java.util.Objects;
import org.pacos.theme.PacosSvgIcon;

/**
 * Change app theme for current user session
 */
public class ThemeManager {

    private static final String COLOR_SCHEME = "color-scheme";

    private ThemeManager() {

    }

    /** Toggles the active theme and updates the supplied theme button icon. */
    public static void changeTheme(Button button) {
        String current = UI.getCurrent().getElement().getStyle().get(COLOR_SCHEME);

        UITheme next = Objects.equals(current, UITheme.DARK.getThemeName()) ? UITheme.LIGHT : UITheme.DARK;
        button.setIcon((next == UITheme.DARK ? PacosSvgIcon.MOON : PacosSvgIcon.SUN).create());
        setTheme(next);
    }

    /** Applies the given theme to the current Vaadin UI. */
    public static void setTheme(UITheme theme) {
        UI.getCurrent().getElement().getStyle()
                .set(COLOR_SCHEME, theme.getThemeName());
    }

    /** Toggles the active theme and returns the new theme. */
    public static UITheme switchTheme() {
        UITheme next = UITheme.DARK.equals(getTheme()) ? UITheme.LIGHT : UITheme.DARK;
        setTheme(next);
        return next;
    }

    public static UITheme getTheme() {
        String current = UI.getCurrent().getElement().getStyle().get(COLOR_SCHEME);
        return Objects.equals(current, UITheme.DARK.getThemeName()) ? UITheme.DARK : UITheme.LIGHT;
    }
}
