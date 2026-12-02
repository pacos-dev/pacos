package org.pacos.theme;

import com.vaadin.flow.component.shared.ThemeVariant;

/** Theme variants for PacOS menus. */
public enum PacosMenuBarVariant implements ThemeVariant {
    COMPACT("menu-compact");

    private final String variantName;

    PacosMenuBarVariant(String variantName) {
        this.variantName = variantName;
    }

    @Override
    public String getVariantName() {
        return variantName;
    }
}
