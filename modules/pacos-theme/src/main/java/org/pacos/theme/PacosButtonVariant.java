package org.pacos.theme;

import com.vaadin.flow.component.shared.ThemeVariant;

public enum PacosButtonVariant implements ThemeVariant {
    MENU_BTN("menu-btn");

    private final String variantName;

    PacosButtonVariant(String variantName) {
        this.variantName = variantName;
    }

    @Override
    public String getVariantName() {
        return variantName;
    }
}
