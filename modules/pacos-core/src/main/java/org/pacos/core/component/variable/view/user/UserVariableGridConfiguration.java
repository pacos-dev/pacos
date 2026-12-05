package org.pacos.core.component.variable.view.user;

import java.util.Objects;
import java.util.UUID;

import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.checkbox.Checkbox;
import com.vaadin.flow.component.grid.GridVariant;
import com.vaadin.flow.component.textfield.TextField;
import com.vaadin.flow.data.binder.Binder;
import com.vaadin.flow.data.renderer.ComponentRenderer;
import com.vaadin.flow.data.validator.StringLengthValidator;
import org.pacos.base.component.Theme;
import org.pacos.common.view.grid.GridMultiSelectExtension;
import org.pacos.common.view.grid.PacosEditableGrid;
import org.pacos.core.component.variable.dto.UserVariableDTO;
import org.pacos.theme.PacosButtonVariant;
import org.pacos.theme.PacosColor;
import org.pacos.theme.PacosSvgIcon;

/** Collection-specific columns and buffered validation for the common editable grid. */
final class UserVariableGridConfiguration {

    private UserVariableGridConfiguration() {
    }

    static void configure(PacosEditableGrid<UserVariableDTO, UUID> grid) {
        grid.addThemeVariants(GridVariant.LUMO_COLUMN_BORDERS, GridVariant.LUMO_WRAP_CELL_CONTENT);
        grid.addThemeName(Theme.SMALL.getName());
        grid.addClassName("no-select");
        grid.setWidthFull();
        grid.setMultiSort(true);
        GridMultiSelectExtension.extend(grid);

        grid.addColumn(new ComponentRenderer<>(row -> enabledCheckbox(grid, row)))
                .setHeader("Enabled").setWidth("80px").setFlexGrow(0)
                .setComparator(UserVariableDTO::isEnabled);
        var name = grid.addColumn(UserVariableDTO::getName).setHeader("Name").setSortable(true).setResizable(true);
        var initial = grid.addColumn(UserVariableDTO::getInitialValue).setHeader("Initial value").setSortable(true).setResizable(true);
        var current = grid.addColumn(UserVariableDTO::getCurrentValue).setHeader("Current value").setSortable(true).setResizable(true);
        grid.addColumn(new ComponentRenderer<>(row -> removeButton(grid, row)))
                .setWidth("56px").setFlexGrow(0);

        Binder<UserVariableDTO> binder = new Binder<>(UserVariableDTO.class);
        TextField nameField = field(grid);
        binder.forField(nameField).asRequired("Name is required")
                .withValidator(new StringLengthValidator("Max length 255", 1, 255))
                .withValidator(value -> !value.isBlank() && uniqueName(grid, value), "Name is empty or already in use")
                .bind(row -> Objects.toString(row.getName(), ""), UserVariableDTO::setName);
        name.setEditorComponent(nameField);

        TextField initialField = field(grid);
        binder.forField(initialField).bind(row -> Objects.toString(row.getInitialValue(), ""), UserVariableDTO::setInitialValue);
        initial.setEditorComponent(initialField);

        TextField currentField = field(grid);
        binder.forField(currentField).bind(row -> Objects.toString(row.getCurrentValue(), ""), UserVariableDTO::setCurrentValue);
        current.setEditorComponent(currentField);

        grid.configureBufferedEditor(binder);
        grid.installAddRowFooter(name);
    }

    private static boolean uniqueName(PacosEditableGrid<UserVariableDTO, UUID> grid, String name) {
        UserVariableDTO editing = grid.getEditor().getItem();
        return grid.rows().stream().filter(row -> row != editing)
                .noneMatch(row -> name.equalsIgnoreCase(row.getName()));
    }

    private static TextField field(PacosEditableGrid<UserVariableDTO, UUID> grid) {
        TextField field = new TextField();
        field.setWidthFull();
        field.getElement().addEventListener("keydown", event -> grid.commitPendingEdit())
                .setFilter("event.code === 'Enter' || event.code === 'NumpadEnter'");
        field.getElement().addEventListener("keydown", event -> grid.getEditor().cancel())
                .setFilter("event.code === 'Escape'");
        return field;
    }

    private static Checkbox enabledCheckbox(PacosEditableGrid<UserVariableDTO, UUID> grid, UserVariableDTO row) {
        Checkbox checkbox = new Checkbox(row.isEnabled());
        checkbox.setEnabled(grid.isRowEditable(row));
        checkbox.addValueChangeListener(event -> {
            if (event.isFromClient() && grid.isRowEditable(row)) {
                row.setEnabled(event.getValue());
                grid.rowEdited(row);
            }
        });
        return checkbox;
    }

    private static Button removeButton(PacosEditableGrid<UserVariableDTO, UUID> grid, UserVariableDTO row) {
        Button button = new Button(PacosSvgIcon.TRASH.create(PacosColor.ERROR));
        button.addThemeNames(PacosButtonVariant.GRID_ACTION.getVariantName(), PacosButtonVariant.DANGER.getVariantName());
        button.addClassName("grid");
        button.setAriaLabel("Remove variable");
        button.addClickListener(event -> grid.removeRow(row.getUuid()));
        return button;
    }
}
