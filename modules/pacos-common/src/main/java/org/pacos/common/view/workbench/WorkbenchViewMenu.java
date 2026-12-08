package org.pacos.common.view.workbench;

import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.contextmenu.ContextMenu;
import com.vaadin.flow.component.contextmenu.MenuItem;
import com.vaadin.flow.component.contextmenu.SubMenu;
import com.vaadin.flow.component.html.Span;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Supplier;

import org.pacos.base.component.workbench.WorkbenchPosition;
import org.pacos.base.component.workbench.WorkbenchState;
import org.pacos.base.component.workbench.WorkbenchViewDefinition;
import org.pacos.theme.PacosSvgIcon;

/**
 * Context menu for one docked or hidden view. Primary button clicks still toggle
 * visibility; movement uses the same layout commands as drag and drop.
 */
final class WorkbenchViewMenu {

    private final ContextMenu menu;
    private final List<Availability> availability = new ArrayList<>();
    private final WorkbenchViewDefinition view;
    private final Set<WorkbenchPosition> positions;
    private final Supplier<WorkbenchState> state;
    private final Consumer<WorkbenchMenu.Move> moveListener;
    private boolean cleared;

    WorkbenchViewMenu(Button target, WorkbenchViewDefinition view, Set<WorkbenchPosition> positions,
                      Supplier<WorkbenchState> state,
                      Consumer<WorkbenchMenu.Move> moveListener, Runnable resetLayout) {
        this.view = view;
        this.positions = Set.copyOf(positions);
        this.state = state;
        this.moveListener = moveListener;
        menu = new ContextMenu(target);
        menu.setOpenOnClick(false);
        target.getElement().setAttribute("aria-haspopup", "menu");
        availability.add(new Availability(menu.addItem("Move up", event -> moveRelative(-1)),
                () -> canMoveRelative(-1)));
        availability.add(new Availability(menu.addItem("Move down", event -> moveRelative(1)),
                () -> canMoveRelative(1)));
        MenuItem destinationItem = menu.addItem("Move to");
        SubMenu destinations = destinationItem.getSubMenu();
        this.positions.stream().sorted().forEach(position -> {
            MenuItem item = destinations.addItem(destinationLabel(position), event -> moveToPosition(position));
            availability.add(new Availability(item, () -> canMoveTo(position)));
        });
        availability.add(new Availability(destinationItem, () -> positions.stream()
                .anyMatch(this::canMoveTo)));
        menu.addItem("Restore default layout", event -> {
            if (!cleared) {
                resetLayout.run();
            }
        });
        menu.addOpenedChangeListener(event -> refresh());
        refresh();
    }

    private boolean canMoveRelative(int delta) {
        WorkbenchState current = state.get();
        WorkbenchPosition position = current.positions().get(view.id());
        int target = current.orders().get(view.id()) + delta;
        return target >= 0 && target < count(current, position);
    }

    /** Reorders only this view, without changing its docking region or visibility. */
    void moveRelative(int delta) {
        if (!cleared && canMoveRelative(delta)) {
            WorkbenchState current = state.get();
            moveListener.accept(new WorkbenchMenu.Move(view.id(), current.positions().get(view.id()),
                    current.orders().get(view.id()) + delta));
        }
    }

    private boolean canMoveTo(WorkbenchPosition position) {
        return positions.contains(position)
                && state.get().positions().get(view.id()) != position;
    }

    /** Appends only this view to another allowed docking region. */
    void moveToPosition(WorkbenchPosition position) {
        if (!cleared && canMoveTo(position)) {
            moveListener.accept(new WorkbenchMenu.Move(view.id(), position, count(state.get(), position)));
        }
    }

    private static int count(WorkbenchState state, WorkbenchPosition position) {
        return (int) state.positions().values().stream().filter(position::equals).count();
    }

    /** Creates a theme-aware docking glyph and label using the shared menu alignment. */
    static Span destinationLabel(WorkbenchPosition position) {
        PacosSvgIcon icon = switch (position) {
            case LEFT_TOP -> PacosSvgIcon.DOCK_LEFT_TOP;
            case LEFT_CENTER -> PacosSvgIcon.DOCK_LEFT_CENTER;
            case LEFT_BOTTOM -> PacosSvgIcon.DOCK_LEFT_BOTTOM;
            case RIGHT_TOP -> PacosSvgIcon.DOCK_RIGHT_TOP;
            case RIGHT_CENTER -> PacosSvgIcon.DOCK_RIGHT_CENTER;
            case RIGHT_BOTTOM -> PacosSvgIcon.DOCK_RIGHT_BOTTOM;
        };
        Span label = new Span();
        label.addClassName("menuitem");
        var glyph = icon.create();
        glyph.getElement().setAttribute("aria-hidden", "true");
        label.add(glyph, new Span(label(position)));
        return label;
    }

    private static String label(WorkbenchPosition position) {
        return switch (position) {
            case LEFT_TOP -> "Left top";
            case LEFT_CENTER -> "Left center";
            case LEFT_BOTTOM -> "Left bottom";
            case RIGHT_TOP -> "Right top";
            case RIGHT_CENTER -> "Right center";
            case RIGHT_BOTTOM -> "Right bottom";
        };
    }

    void refresh() {
        if (!cleared) {
            availability.forEach(item -> item.item().setEnabled(item.enabled().getAsBoolean()));
        }
    }

    /** Removes the menu target and command listeners on definitive workbench disposal. */
    void clear() {
        if (cleared) {
            return;
        }
        cleared = true;
        menu.close();
        menu.setTarget(null);
        menu.removeAll();
        availability.clear();
    }

    private record Availability(MenuItem item, BooleanSupplier enabled) {
    }
}
