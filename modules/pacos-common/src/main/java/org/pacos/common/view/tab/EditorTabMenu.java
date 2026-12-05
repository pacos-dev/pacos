package org.pacos.common.view.tab;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;

import com.vaadin.flow.component.contextmenu.ContextMenu;
import com.vaadin.flow.component.contextmenu.MenuItem;
import com.vaadin.flow.component.html.Span;
import org.pacos.common.view.action.ComponentAction;

/** Context menu presentation; all document commands are delegated to the owning sheet. */
final class EditorTabMenu {

    private EditorTabMenu() {
    }

    static ContextMenu create(EditorTabHeader header,
            BooleanSupplier available, List<ComponentAction> commands) {
        ContextMenu menu = new ContextMenu(header);
        try {
            configure(menu, available, commands);
            return menu;
        } catch (RuntimeException exception) {
            menu.setTarget(null);
            menu.removeAll();
            throw exception;
        }
    }

    private static void configure(ContextMenu menu, BooleanSupplier available, List<ComponentAction> commands) {
        menu.setOpenOnClick(false);
        Map<ComponentAction, MenuItem> items = new LinkedHashMap<>();
        for (ComponentAction action : commands) {
            MenuItem item = menu.addItem(createLabel(action), event -> {
                if (available.getAsBoolean()) {
                    action.invoke();
                }
            });
            items.put(action, item);
        }
        Runnable refresh = () -> items.forEach((action, item) -> {
            item.setVisible(action.visible().getAsBoolean());
            item.setEnabled(available.getAsBoolean() && action.enabled().getAsBoolean());
        });
        refresh.run();
        menu.addOpenedChangeListener(event -> refresh.run());
    }

    private static Span createLabel(ComponentAction action) {
        Span label = new Span();
        label.addClassName("menuitem");
        if (action.icon() != null) {
            label.add(action.icon().get());
        }
        label.add(new Span(action.label()));
        return label;
    }
}
