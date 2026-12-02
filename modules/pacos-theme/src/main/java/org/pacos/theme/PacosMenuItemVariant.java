package org.pacos.theme;

import com.vaadin.flow.component.shared.ThemeVariant;

/** Theme variants for PacOS menus. */
public enum PacosMenuItemVariant implements ThemeVariant {
    ACTION("menu-action"),
    DESTRUCTIVE("menu-destructive");

    private final String variantName;

    PacosMenuItemVariant(String variantName) {
        this.variantName = variantName;
    }

    @Override
    public String getVariantName() {
        return variantName;
    }
}
