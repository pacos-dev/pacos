package org.pacos.theme;

public enum PacosStyle {

    BACKGROUND("background"),
    MENU_SYSTEM("menu-system"),
    MENU_ACTIONS("menu-actions"),
    MENU_BTN("menu-btn");

    private final String style;

    PacosStyle(final String style) {
        this.style = style;
    }

    public String getStyle() {
        return style;
    }
}
