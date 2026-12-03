package org.pacos.core.component.menu;

import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.icon.SvgIcon;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.component.popover.Popover;
import com.vaadin.flow.component.popover.PopoverPosition;
import com.vaadin.flow.component.popover.PopoverVariant;

import org.pacos.base.component.Style;
import org.pacos.base.event.UISystem;
import org.pacos.base.session.UserSession;
import org.pacos.core.system.event.OpenUserSettingsEvent;
import org.pacos.core.system.proxy.AppProxy;
import org.pacos.core.system.theme.ThemeManager;
import org.pacos.core.system.theme.UITheme;
import org.pacos.core.system.window.OnboardingWindow;
import org.pacos.theme.PacosSvgIcon;

/**
 * Provides a compact entry point for user settings, appearance and help actions.
 */
public class UserPanelPopover extends Popover {

    private final Div appearanceAction;
    private Span appearanceDescription;

    public UserPanelPopover(AppProxy appProxy, UISystem uiSystem) {
        this.appearanceAction = createAction("Appearance", "Switch between Light and Dark mode", PacosSvgIcon.APPEARANCE, this::toggleAppearance);

        setWidth("300px");
        setThemeVariants(PopoverVariant.ARROW);
        setPosition(PopoverPosition.BOTTOM_END);
        setOpenOnClick(true);
        setCloseOnOutsideClick(true);
        setModal(false);

        VerticalLayout content = new VerticalLayout();
        content.setPadding(false);
        content.setSpacing(false);
        content.setWidthFull();
        content.addClassName("user-panel-content");
        content.getStyle().set(Style.USER_SELECT.value(), "none");

        content.add(createAction("Change password", "Update your account password", PacosSvgIcon.KEY, () -> {
            setOpened(false);
            OpenUserSettingsEvent.fireEvent(uiSystem, appProxy.getRegistryProxy());
        }));

        content.add(appearanceAction);
        updateAppearanceStatus();

        Div divider = new Div();
        divider.addClassName("user-panel-divider");
        divider.getElement().setAttribute("role", "separator");
        content.add(divider);

        content.add(createAction("Documentation", PacosSvgIcon.DOCUMENTATION, () -> {
            setOpened(false);
            UI.getCurrent().getPage().open("https://pacos.dev/docs/user", "_blank");
        }));

        if (OnboardingWindow.isEligibleUser(UserSession.getCurrent())) {
            content.add(createAction("Getting Started", PacosSvgIcon.GETTING_STARTED, () -> {
                setOpened(false);
                OnboardingWindow.openManuallyForEligibleUser();
            }));
        }

        add(content);
    }

    private Div createAction(String title, PacosSvgIcon icon, Runnable action) {
        Div item = new Div();
        item.setWidthFull();
        item.addClassName("user-panel-action");
        SvgIcon actionIcon = icon.create();
        Span titleText = new Span(title);
        titleText.addClassName("user-panel-title");
        item.add(actionIcon, titleText);
        item.addClickListener(event -> action.run());
        item.getElement().setAttribute("role", "button");
        item.getElement().setAttribute("tabindex", "0");
        item.getElement().setAttribute("aria-label", title);
        return item;
    }

    private Div createAction(String title, String description, PacosSvgIcon icon, Runnable action) {
        Div item = new Div();
        item.setWidthFull();
        item.addClassName("user-panel-action");
        SvgIcon actionIcon = icon.create();
        Span titleText = new Span(title);
        titleText.addClassName("user-panel-title");
        Span descriptionText = new Span(description);
        descriptionText.addClassName("user-panel-description");
        if ("Appearance".equals(title)) {
            appearanceDescription = descriptionText;
        }
        item.add(actionIcon, titleText, descriptionText);
        item.addClickListener(event -> action.run());
        item.getElement().setAttribute("role", "button");
        item.getElement().setAttribute("tabindex", "0");
        item.getElement().setAttribute("aria-label", title + ". " + description);
        return item;
    }

    /** Toggles the current UI theme and refreshes the active-theme description. */
    private void toggleAppearance() {
        ThemeManager.switchTheme();
        updateAppearanceStatus();
        close();
    }

    /** Updates the appearance action description to match the current UI theme. */
    private void updateAppearanceStatus() {
        UITheme current = ThemeManager.getTheme();
        appearanceDescription.setText("Currently active: "
                + (UITheme.DARK.equals(current) ? "Dark" : "Light"));
    }
}
