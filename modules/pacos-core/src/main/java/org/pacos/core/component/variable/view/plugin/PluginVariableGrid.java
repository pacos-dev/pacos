package org.pacos.core.component.variable.view.plugin;

import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.pacos.common.view.grid.EditableGridEvent;
import org.pacos.common.view.grid.PacosEditableGrid;
import org.pacos.core.component.variable.dto.UserVariableDTO;
import org.pacos.core.component.variable.event.user.RemoveUserVariableEvent;
import org.pacos.core.component.variable.event.user.UpdateUserVariableEvent;
import org.pacos.core.component.variable.proxy.UserVariableCollectionProxy;
import org.pacos.core.component.variable.proxy.UserVariableProxy;
import org.pacos.core.component.variable.view.user.UserVariableGridConfiguration;

/** Editable variable grid used by the variable plugin. */
final class PluginVariableGrid extends VerticalLayout {

    private final PacosEditableGrid<UserVariableDTO, UUID> grid;
    private Integer collectionId;
    private boolean addingAllowed;

    PluginVariableGrid(UserVariableProxy userVariableProxy,
                       UserVariableCollectionProxy userVariableCollectionProxy) {
        grid = new PacosEditableGrid<>(UserVariableDTO::getUuid, this::newVariable);
        configureGrid(userVariableProxy, userVariableCollectionProxy);
        add(grid);
        setSizeFull();
        setPadding(false);
        setSpacing(false);
        grid.addFocusListener(event -> getElement().setAttribute("focused", true));
        grid.addBlurListener(event -> getElement().setAttribute("focused", false));
    }

    private void configureGrid(UserVariableProxy userVariableProxy,
                               UserVariableCollectionProxy userVariableCollectionProxy) {
        UserVariableGridConfiguration.configure(grid);
        grid.setMutationPolicies(() -> addingAllowed, row -> true, row -> true);
        grid.addMutationListener(event -> {
            if (event.kind() == EditableGridEvent.Kind.EDITED) {
                UpdateUserVariableEvent.fireEvent(event.row(), userVariableProxy, userVariableCollectionProxy);
                grid.getDataProvider().refreshItem(event.row());
            } else if (event.kind() == EditableGridEvent.Kind.REMOVED) {
                RemoveUserVariableEvent.fireEvent(event.row(), userVariableProxy, userVariableCollectionProxy);
            }
        });
    }

    private UserVariableDTO newVariable() {
        UserVariableDTO variable = new UserVariableDTO();
        variable.setCollectionId(collectionId);
        variable.setName("");
        variable.setInitialValue("");
        variable.setCurrentValue("");
        return variable;
    }

    void setVariables(List<UserVariableDTO> variables) {
        if (variables != null && !variables.isEmpty()) {
            collectionId = variables.getFirst().getCollectionId();
        }
        if (variables == null) {
            grid.loadRows(List.of());
            grid.setEnabled(false);
        } else {
            grid.loadRows(variables);
            grid.setEnabled(true);
        }
    }

    void updateVariableList(List<UserVariableDTO> variables) {
        setVariables(variables);
    }

    void setCollectionId(Integer collectionId) {
        this.collectionId = collectionId;
    }

    void setAddingAllowed(boolean addingAllowed) {
        this.addingAllowed = addingAllowed;
        grid.refreshPolicies();
    }

    List<UserVariableDTO> getVariables() {
        return grid.rows();
    }

    Set<UserVariableDTO> getSelectedItems() {
        return grid.getSelectedItems();
    }

    void select(UserVariableDTO variable) {
        grid.select(variable);
    }

    void setEmptyStateComponent(Component component) {
        grid.setEmptyStateComponent(component);
    }

    PacosEditableGrid<UserVariableDTO, UUID> grid() {
        return grid;
    }
}
