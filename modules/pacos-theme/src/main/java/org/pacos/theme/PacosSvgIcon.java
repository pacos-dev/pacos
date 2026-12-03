package org.pacos.theme;

import com.vaadin.flow.component.icon.SvgIcon;

/** SVG icons provided by the PacOS theme. */
public enum PacosSvgIcon {

    VARIABLE("variable.svg"),
    KEY("key-round.svg"),
    APPEARANCE("sun-moon.svg"),
    DOCUMENTATION("book-open.svg"),
    GETTING_STARTED("rocket.svg");

    private final String fileName;

    PacosSvgIcon(String fileName) {
        this.fileName = fileName;
    }

    /**
     * Creates a new icon component using the standalone SVG resource.
     *
     * @return a new SVG icon
     */
    public SvgIcon create() {
        return new SvgIcon("icons/" + fileName);
    }
}
