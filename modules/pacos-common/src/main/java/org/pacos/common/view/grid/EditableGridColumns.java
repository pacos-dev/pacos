package org.pacos.common.view.grid;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;

import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.checkbox.Checkbox;
import com.vaadin.flow.component.contextmenu.ContextMenu;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.icon.VaadinIcon;
import com.vaadin.flow.shared.Registration;
import org.pacos.common.view.grid.EditableGridColumnLayout.ColumnState;

/** Owns column preferences and the optional visibility menu. */
final class EditableGridColumns<T> {

    private final Grid<T> grid;
    private final List<Consumer<EditableGridColumnLayout>> listeners = new ArrayList<>();
    private final Map<String, Checkbox> controls = new LinkedHashMap<>();
    private Set<String> required = Set.of();
    private Grid.Column<T> action;
    private ContextMenu menu;
    private Button trigger;
    private boolean applying;

    EditableGridColumns(Grid<T> grid) {
        this.grid = grid;
        grid.addColumnReorderListener(event -> {
            if (event.isFromClient() && !applying && (!listeners.isEmpty() || action != null)) {
                handleReorder(event.getColumns());
            }
        });
        grid.addColumnResizeListener(event -> {
            if (event.isFromClient() && !applying && !listeners.isEmpty()) {
                publish();
            }
        });
    }

    EditableGridColumnLayout snapshot() {
        return snapshot(grid.getColumns());
    }

    private EditableGridColumnLayout snapshot(List<Grid.Column<T>> columns) {
        List<ColumnState> states = new ArrayList<>();
        for (Grid.Column<T> column : columns) {
            String key = column.getKey();
            if (key == null || key.isBlank()) {
                throw new IllegalStateException("Layout preferences require stable keys for every column");
            }
            states.add(new ColumnState(key, column.isVisible(), column.getWidth()));
        }
        return new EditableGridColumnLayout(states);
    }

    void apply(EditableGridColumnLayout layout) {
        apply(layout, null);
    }

    void apply(EditableGridColumnLayout layout, String footerKey) {
        Objects.requireNonNull(layout, "layout");
        Set<String> protectedKeys = new HashSet<>(required);
        if (footerKey != null) {
            protectedKeys.add(footerKey);
        }
        EditableGridColumnLayout resolved = EditableGridColumnPolicy.resolve(snapshot(), layout,
                protectedKeys, action == null ? null : action.getKey());
        applying = true;
        try {
            grid.setColumnOrder(resolved.columns().stream().map(state -> grid.getColumnByKey(state.key())).toList());
            for (ColumnState state : resolved.columns()) {
                Grid.Column<T> column = grid.getColumnByKey(state.key());
                column.setVisible(state.visible());
                if (state.width() != null && !state.width().isBlank()) {
                    column.setWidth(state.width());
                }
            }
            refreshControls();
        } finally {
            applying = false;
        }
    }

    Registration addListener(Consumer<EditableGridColumnLayout> listener) {
        snapshot();
        Consumer<EditableGridColumnLayout> subscription = Objects.requireNonNull(listener, "listener")::accept;
        listeners.add(subscription);
        return () -> listeners.remove(subscription);
    }

    Component configureVisibility(Grid.Column<T> actionColumn, Map<String, String> labels, Set<String> requiredKeys) {
        Objects.requireNonNull(actionColumn, "actionColumn");
        if (!grid.getColumns().contains(actionColumn)) {
            throw new IllegalArgumentException("Action column must belong to this grid");
        }
        snapshot();
        if (menu != null) {
            menu.setTarget(null);
            menu.removeAll();
        }
        controls.clear();
        action = actionColumn;
        required = Set.copyOf(requiredKeys);
        trigger = new Button(VaadinIcon.COGS.create());
        trigger.setAriaLabel("Configure columns");
        trigger.setTooltipText("Configure visible columns");
        trigger.addClassName("pacos-grid-columns-trigger");
        menu = new ContextMenu(trigger);
        menu.setOpenOnClick(true);
        for (Grid.Column<T> column : grid.getColumns()) {
            String key = column.getKey();
            if (column == action) {
                continue;
            }
            Checkbox checkbox = new Checkbox(labels.getOrDefault(key, key));
            checkbox.setEnabled(!required.contains(key));
            checkbox.addValueChangeListener(event -> {
                if (event.isFromClient() && !applying && !required.contains(key)) {
                    changeVisibility(key, event.getValue());
                }
            });
            menu.addItem(checkbox).setKeepOpen(true);
            controls.put(key, checkbox);
        }
        menu.addOpenedChangeListener(event -> {
            if (event.isOpened()) {
                refreshControls();
            }
        });
        action.setFrozenToEnd(true);
        action.setResizable(false);
        apply(snapshot());
        return trigger;
    }

    void changeVisibility(String key, boolean visible) {
        Grid.Column<T> column = grid.getColumnByKey(key);
        if (column == null || column == action || required.contains(key) || column.isVisible() == visible) {
            return;
        }
        column.setVisible(visible);
        refreshControls();
        publish();
    }

    private void handleReorder(List<Grid.Column<T>> columns) {
        apply(snapshot(columns));
        publish();
    }

    private void refreshControls() {
        controls.forEach((key, checkbox) -> checkbox.setValue(grid.getColumnByKey(key).isVisible()));
    }

    private void publish() {
        if (!listeners.isEmpty()) {
            EditableGridColumnLayout layout = snapshot();
            List.copyOf(listeners).forEach(listener -> listener.accept(layout));
        }
    }
}
