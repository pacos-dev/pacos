package org.pacos.core.component.menu;

import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.icon.SvgIcon;
import com.vaadin.flow.component.popover.Popover;
import com.vaadin.flow.component.popover.PopoverPosition;
import com.vaadin.flow.shared.Registration;
import java.util.Objects;

import org.pacos.base.component.statusbar.StatusBarContent;
import org.pacos.base.component.statusbar.StatusBarExtension;
import org.pacos.base.component.statusbar.StatusBarState;
import org.pacos.base.session.UserSession;
import org.pacos.core.component.plugin.manager.PluginResource;
import org.pacos.core.component.session.service.ServiceListener;
import org.pacos.theme.PacosButtonVariant;

/** Owns one desktop status item and its session-local popover lifecycle. */
final class StatusBarEntry {
    private final StatusBar bar;
    private final UserSession session;
    private final StatusBarExtension extension;
    private final Button button = new Button();
    private final Span label = new Span();
    private final Popover popover = new Popover();
    private final Registration registration;
    private final Registration clickRegistration;
    private final Registration openedRegistration;
    private StatusBarContent content;
    private String icon;

    StatusBarEntry(StatusBar bar, UserSession session, StatusBarKey key, StatusBarExtension extension) {
        this.bar = bar;
        this.session = session;
        this.extension = extension;
        button.addThemeName(PacosButtonVariant.MENU_BTN.getVariantName());
        button.addClassName("status-bar-button");
        label.addClassName("status-bar-label");
        button.getElement().appendChild(label.getElement());
        popover.setTarget(button);
        popover.setPosition(PopoverPosition.BOTTOM_END);
        popover.setOpenOnClick(false);
        popover.setOpenOnHover(false);
        popover.setOpenOnFocus(false);
        popover.setModal(true);
        popover.setCloseOnOutsideClick(true);
        popover.setCloseOnEsc(true);
        clickRegistration = button.addClickListener(event -> {
            if (popover.isOpened()) {
                popover.setOpened(false);
                closeContent();
            } else if (PluginResource.getStatusBarOwners().stream().anyMatch(owner -> owner.activationId().equals(key.owner()))
                    && StatusBar.scoped(extension, () -> extension.isAllowed(session) && extension.getState(session).visible())) {
                content = StatusBar.scoped(extension, () -> extension.createContent(session));
                try {
                    popover.add(StatusBar.scoped(extension, content::getComponent));
                    popover.setOpened(true);
                } catch (RuntimeException failure) {
                    closeContent();
                    throw failure;
                }
            }
        });
        openedRegistration = popover.addOpenedChangeListener(event -> {
            if (!event.isOpened()) {
                closeContent();
            }
        });
        registration = StatusBar.scoped(extension, () -> extension.addStateChangeListener(() -> bar.getUI().ifPresent(ServiceListener::refreshStatusBar)));
        bar.add(button, popover);
    }

    void refresh() {
        StatusBarState state = StatusBar.scoped(extension, () -> extension.getState(session));
        if (!Objects.equals(icon, state.svgIconPath())) {
            button.setIcon(new SvgIcon(state.svgIconPath()));
            icon = state.svgIconPath();
        }
        label.setText(state.label() == null ? "" : state.label());
        label.setVisible(true);
        label.getElement().getClassList().set("status-bar-dot", state.label() == null || state.label().isBlank());
        button.setTooltipText(state.tooltip());
        button.setVisible(state.visible());
        if (state.visible() && content != null) {
            StatusBar.scoped(extension, () -> {
                content.refresh();
                return null;
            });
        }
        if (!state.visible()) {
            popover.setOpened(false);
            closeContent();
        }
    }

    private void closeContent() {
        if (content != null) {
            StatusBarContent previous = content;
            content = null;
            try {
                StatusBar.scoped(extension, () -> {
                    previous.close();
                    return null;
                });
            } finally {
                popover.removeAll();
            }
        }
    }

    void close() {
        try {
            StatusBar.scoped(extension, () -> {
                registration.remove();
                return null;
            });
        } finally {
            try {
                clickRegistration.remove();
                openedRegistration.remove();
                popover.setOpened(false);
                closeContent();
            } finally {
                bar.remove(button, popover);
            }
        }
    }
}
