package org.pacos.core.system.theme;

import com.vaadin.flow.component.shared.ThemeVariant;

public enum PacosPopoverVariant implements ThemeVariant {
    DOCK("dock");

    private final String variantName;

    PacosPopoverVariant(String variantName) {
        this.variantName = variantName;
    }

    @Override
    public String getVariantName() {
        return variantName;
    }
}
