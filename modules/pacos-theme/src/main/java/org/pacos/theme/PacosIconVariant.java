package org.pacos.theme;

import com.vaadin.flow.component.icon.Icon;
import com.vaadin.flow.component.shared.ThemeVariant;

public enum PacosIconVariant implements ThemeVariant {
    RED_CIRCLE("red-circle");

    private final String variantName;

    PacosIconVariant(String variantName) {
        this.variantName = variantName;
    }

    @Override
    public String getVariantName() {
        return variantName;
    }

    public void applyTo(Icon icon) {
        icon.getElement().getThemeList().add(variantName);
    }
}
