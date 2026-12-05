package org.pacos.base.window;

import com.vaadin.flow.component.icon.SvgIcon;

import org.pacos.base.component.Theme;
import org.pacos.base.utils.component.HorizontalLayoutUtils;
import org.pacos.base.window.config.impl.ModalWindowConfig;
import org.pacos.theme.PacosColor;
import org.pacos.theme.PacosSvgIcon;

/**
 * Basic window implementation not managed by spring. Configuration is provided directly through the constructor.
 */
public class ModalWindow extends DesktopWindow {

    public ModalWindow(ModalWindowConfig moduleConfig) {
        super(moduleConfig);
        if (moduleConfig.isWarning()) {
            this.addThemeName(Theme.BLACK_WINDOW.getName());
            this.removeThemeName("app-dialog");
        }
        allowCloseOnEsc();
        moduleConfig.getWindowState().apply(this);
        add(moduleConfig.getContent());
        if (moduleConfig.isWarning()) {
            SvgIcon warningIcon = PacosSvgIcon.WARNING.create(PacosColor.WARNING);
            warningIcon.setSize("40px");
            warningIcon.getStyle().set("flex-shrink", "0");
            warningIcon.getStyle().set("margin", "10px 15px 15px 25px");
            warningIcon.getStyle().set("user-select", "none");
            warningIcon.getElement().setAttribute("aria-hidden", "true");
            add(HorizontalLayoutUtils.defaults(warningIcon, moduleConfig.getContent()));
        } else {
            add(moduleConfig.getContent());
        }
    }
}
