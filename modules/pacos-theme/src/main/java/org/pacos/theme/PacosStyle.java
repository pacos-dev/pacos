package org.pacos.theme;

public enum PacosStyle {

    BACKGROUND("background"),
    MENU_SYSTEM("menu-system"),
    MENU_ACTIONS("menu-actions"),
    SETTINGS_BACKGROUND_GRID("settings-background-grid");

    private final String style;

    PacosStyle(final String style) {
        this.style = style;
    }

    public String getStyle() {
        return style;
    }
}
