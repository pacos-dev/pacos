package org.pacos.theme;

import com.vaadin.flow.component.shared.ThemeVariant;

public enum PacosButtonVariant implements ThemeVariant {
    MENU_BTN("menu-btn"),
    GRID_ACTION("grid-action"),
    GRID_BUTTON("grid-button"),
    DANGER("danger"),
    NEUTRAL("neutral");

    private final String variantName;

    PacosButtonVariant(String variantName) {
        this.variantName = variantName;
    }

    @Override
    public String getVariantName() {
        return variantName;
    }
}
