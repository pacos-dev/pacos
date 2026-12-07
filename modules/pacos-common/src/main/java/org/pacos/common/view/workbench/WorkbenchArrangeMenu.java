package org.pacos.common.view.workbench;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Supplier;

import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.contextmenu.ContextMenu;
import com.vaadin.flow.component.contextmenu.MenuItem;
import com.vaadin.flow.component.contextmenu.SubMenu;

import org.pacos.base.component.workbench.WorkbenchDefinition;
import org.pacos.base.component.workbench.WorkbenchPosition;
import org.pacos.base.component.workbench.WorkbenchState;
import org.pacos.base.component.workbench.WorkbenchView;
import org.pacos.base.component.workbench.WorkbenchViewDefinition;
import org.pacos.theme.PacosSvgIcon;

/**
 * Keyboard-accessible alternative to rail drag and drop. Uses the same move commands
 * and current layout state as pointer interaction, never a separate ordering model.
 */
final class WorkbenchArrangeMenu {

    private final Button button = new Button(PacosSvgIcon.ELLIPSIS_VERTICAL.create());
    private final ContextMenu menu = new ContextMenu(button);
    private final List<Availability> availability = new ArrayList<>();
    private final Supplier<WorkbenchState> state;
    private final Consumer<WorkbenchMenu.Move> moveListener;

    WorkbenchArrangeMenu(WorkbenchDefinition definition, Map<String, ? extends WorkbenchView<?>> views,
            Supplier<WorkbenchState> state, Consumer<WorkbenchMenu.Move> moveListener, Runnable reset) {
        this.state = state;
        this.moveListener = moveListener;
        button.addClassName("pacos-workbench-rail-button");
        button.setAriaLabel("Arrange panels");
        button.setTooltipText("Arrange panels");
        menu.setOpenOnClick(true);
        definition.views().forEach(view -> createViewMenu(view, views.get(view.id()).label()));
        menu.addItem("Reset layout", event -> reset.run());
        menu.addOpenedChangeListener(event -> refresh());
        refresh();
    }

    Button button() {
        return button;
    }

    private void createViewMenu(WorkbenchViewDefinition view, String label) {
        String id = view.id();
        SubMenu commands = menu.addItem(label).getSubMenu();
        availability.add(new Availability(commands.addItem("Move up", event -> moveRelative(id, -1)),
                () -> canMoveRelative(id, -1)));
        availability.add(new Availability(commands.addItem("Move down", event -> moveRelative(id, 1)),
                () -> canMoveRelative(id, 1)));
        view.allowedPositions().stream().sorted().forEach(position -> {
            MenuItem item = commands.addItem("Move to " + label(position),
                    event -> moveToPosition(view, position));
            availability.add(new Availability(item, () -> state.get().positions().get(id) != position));
        });
    }

    private boolean canMoveRelative(String id, int delta) {
        WorkbenchState current = state.get();
        WorkbenchPosition position = current.positions().get(id);
        int target = current.orders().get(id) + delta;
        return target >= 0 && target < count(current, position);
    }

    void moveRelative(String id, int delta) {
        if (canMoveRelative(id, delta)) {
            WorkbenchState current = state.get();
            moveListener.accept(new WorkbenchMenu.Move(id, current.positions().get(id),
                    current.orders().get(id) + delta));
        }
    }

    void moveToPosition(WorkbenchViewDefinition view, WorkbenchPosition position) {
        WorkbenchState current = state.get();
        if (view.allowedPositions().contains(position) && current.positions().get(view.id()) != position) {
            moveListener.accept(new WorkbenchMenu.Move(view.id(), position, count(current, position)));
        }
    }

    private static int count(WorkbenchState state, WorkbenchPosition position) {
        return (int) state.positions().values().stream().filter(position::equals).count();
    }

    private static String label(WorkbenchPosition position) {
        return switch (position) {
            case LEFT_TOP -> "left top";
            case LEFT_CENTER -> "left center";
            case LEFT_BOTTOM -> "left bottom";
            case RIGHT_TOP -> "right top";
            case RIGHT_CENTER -> "right center";
            case RIGHT_BOTTOM -> "right bottom";
        };
    }

    private void refresh() {
        availability.forEach(item -> item.item().setEnabled(item.enabled().getAsBoolean()));
    }

    /** Detaches the menu and releases all command callbacks. */
    void clear() {
        menu.setTarget(null);
        menu.removeAll();
        availability.clear();
    }

    private record Availability(MenuItem item, BooleanSupplier enabled) {
    }
}
