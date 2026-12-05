package org.pacos.base.utils.component;

import com.vaadin.flow.component.icon.Icon;
import com.vaadin.flow.component.icon.IconFactory;
import com.vaadin.flow.component.icon.VaadinIcon;
import org.pacos.base.component.Color;


public class IconUtils extends Icon {

    /** @deprecated Use theme-aware icons with PacosColor. Scheduled for removal in 3.9.0. */
    @Deprecated(forRemoval = true)
    @SuppressWarnings({"java:S1133", "java:S5738", "removal"})
    public static Icon colorIcon(IconFactory icon, Color color) {
        final Icon ic = icon.create();
        ic.getElement().setAttribute(color.name(), color.getColor());
        return ic;
    }

    /** @deprecated Use theme-aware icons with PacosColor. Scheduled for removal in 3.9.0. */
    @Deprecated(forRemoval = true)
    @SuppressWarnings({"java:S1133", "java:S5738", "removal"})
    public static Icon colorIcon(IconFactory icon, Color color, String tooltip) {
        final Icon ic = colorIcon(icon, color);
        ic.setTooltipText(tooltip);
        return ic;
    }

    public static Icon tetiaryIcon(VaadinIcon icon) {
        final Icon ic = new Icon(icon);
        ic.setColor("var(--pacos-color-secondary)");
        return ic;
    }
}
