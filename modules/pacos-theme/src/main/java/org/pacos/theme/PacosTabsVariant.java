package org.pacos.theme;

import com.vaadin.flow.component.shared.ThemeVariant;

/**
 * PacOS variants for horizontal tabs and tab sheets.
 */
public enum PacosTabsVariant implements ThemeVariant {
    NEUTRAL("neutral");

    private final String variantName;

    PacosTabsVariant(String variantName) {
        this.variantName = variantName;
    }

    @Override
    public String getVariantName() {
        return variantName;
    }
}
