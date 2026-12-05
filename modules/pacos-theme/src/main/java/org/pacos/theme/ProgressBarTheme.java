package org.pacos.theme;

import com.vaadin.flow.component.shared.ThemeVariant;

/** PacOS progress bar themes. */
public enum ProgressBarTheme implements ThemeVariant {
    BRAND_PROGRESS("brand-progress");

    private final String variantName;

    ProgressBarTheme(String variantName) {
        this.variantName = variantName;
    }

    @Override
    public String getVariantName() {
        return variantName;
    }
}
