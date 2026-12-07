package org.pacos.common.view.action;

import java.util.List;
import java.util.Objects;

import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.contextmenu.ContextMenu;
import com.vaadin.flow.component.contextmenu.MenuItem;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.shared.Registration;
import org.pacos.base.utils.component.ButtonUtils;
import org.pacos.theme.PacosSvgIcon;

/** Presents registry actions as neutral buttons or a compact overflow menu. */
public final class ActionBar extends Div {

    public enum Position {
        PREFIX, SUFFIX
    }

    private final transient ActionRegistry registry;
    private final Position position;
    private Registration subscription;
    private ContextMenu menu;

    public ActionBar(ActionRegistry registry, Position position) {
        this.registry = Objects.requireNonNull(registry, "registry");
        this.position = Objects.requireNonNull(position, "position");
        addClassName("pacos-action-bar");
        addAttachListener(event -> {
            if (subscription == null) {
                subscription = registry.addChangeListener(this::refresh);
            }
            refresh();
        });
        addDetachListener(event -> {
            if (subscription != null) {
                subscription.remove();
                subscription = null;
            }
        });
        refresh();
    }

    /** Rebuilds the presentation from the current visible actions. */
    public void refresh() {
        if (menu != null) {
            menu.setTarget(null);
            menu.removeAll();
            menu = null;
        }
        removeAll();
        List<ComponentAction> visible = registry.actions().stream()
                .filter(action -> action.visible().getAsBoolean()).toList();
        setVisible(!visible.isEmpty());
        if (visible.isEmpty()) {
            return;
        }
        if (visible.size() == 1) {
            add(createButton(visible.getFirst()));
        } else if (position == Position.PREFIX) {
            add(createButton(visible.getFirst()), createOverflow(visible.subList(1, visible.size())));
        } else {
            add(createOverflow(visible));
        }
    }

    private Button createButton(ComponentAction action) {
        Button button = new ButtonUtils(action.iconOnly() ? "" : action.label()).asNeutral();
        if (action.iconOnly()) {
            button.addThemeName("icon");
            button.addClassName("pacos-action-icon-only");
        }
        button.setAriaLabel(action.label());
        if (action.icon() != null) {
            button.setIcon(action.icon().get());
        }
        button.setTooltipText(action.tooltip() == null ? action.label() : action.tooltip());
        button.setEnabled(action.enabled().getAsBoolean());
        button.addClickListener(event -> registry.invoke(action.id()));
        return button;
    }

    private Button createOverflow(List<ComponentAction> actions) {
        Button button = new Button(PacosSvgIcon.ELLIPSIS_VERTICAL.create());
        button.addThemeNames("icon", "tertiary");
        button.addClassName("pacos-action-overflow");
        button.setAriaLabel("More actions");
        button.setTooltipText("More actions");
        menu = new ContextMenu(button);
        menu.setOpenOnClick(true);
        for (ComponentAction action : actions) {
            Span label = new Span();
            label.addClassName("menuitem");
            if (action.icon() != null) {
                Component icon = action.icon().get();
                label.add(icon);
            }
            label.add(new Span(action.label()));
            MenuItem item = menu.addItem(label, event -> registry.invoke(action.id()));
            item.setEnabled(action.enabled().getAsBoolean());
        }
        return button;
    }
}
