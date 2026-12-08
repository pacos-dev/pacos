package org.pacos.theme;

import com.vaadin.flow.component.shared.ThemeVariant;

public enum PacosLayoutVariant implements ThemeVariant {
    SURFACE("surface"),
    INLINE_FORM("inline-form"),
    SMALL("small");

    private final String variantName;

    PacosLayoutVariant(String variantName) {
        this.variantName = variantName;
    }

    @Override
    public String getVariantName() {
        return variantName;
    }
}
