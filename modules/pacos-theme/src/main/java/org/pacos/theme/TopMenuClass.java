package org.pacos.theme;

public enum TopMenuClass {
    BOARD("board"),
    ICON_TILE("app_icon"),
    ICON_IMAGE("appicon"),
    TITLE("title"),
    BLINK_IMAGE("blink-image");

    private final String name;

    TopMenuClass(String name) {
        this.name = name;
    }

    public String getName() {
        return name;
    }
}
