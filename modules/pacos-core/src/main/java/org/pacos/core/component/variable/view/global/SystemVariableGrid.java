package org.pacos.core.component.variable.view.global;

import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.grid.GridSingleSelectionModel;
import org.pacos.base.component.Style;
import org.pacos.base.event.UISystem;
import org.pacos.base.event.Notifier;
import org.pacos.base.variable.ScopeDefinition;
import org.pacos.core.component.variable.dto.SystemVariableDTO;
import org.pacos.core.component.variable.dto.mapper.SystemVariableToVariableMapper;
import org.pacos.core.component.variable.event.global.EditVariableItemEvent;
import org.pacos.core.component.variable.system.global.GlobalVariableEvent;
import org.pacos.core.component.variable.system.global.GlobalVariableSystem;
import org.vaadin.addons.variablefield.data.Scope;

import java.util.List;
import java.util.Set;

import com.vaadin.flow.component.html.Span;

public class SystemVariableGrid extends Grid<SystemVariableDTO> {

    private final transient List<SystemVariableDTO> items;
    private final transient GlobalVariableSystem system;
    private Set<Integer> modifiedIds = Set.of();
    private final transient Notifier refreshListener = value -> refreshEntry((SystemVariableDTO) value);
    private final transient Notifier addListener = value -> addItem((SystemVariableDTO) value);
    private final transient Notifier removeListener = value -> removeEntry((SystemVariableDTO) value);
    private static final Scope SYSTEM_SCOPE = ScopeDefinition.SYSTEM;

    public SystemVariableGrid(GlobalVariableSystem system) {
        super(SystemVariableDTO.class, false);
        this.system = system;
        system.setVariableGrid(this);
        addComponentColumn(this::renderName).setHeader(new VariableMenuBar(system));
        this.items = system.getSystemVariableProxy().loadVariables();
        setHeightFull();
        setItems(items);
        addItemDoubleClickListener(e -> EditVariableItemEvent.fireEvent(e.getItem(), system));
        setSelectionMode(SelectionMode.SINGLE);
        GridSingleSelectionModel<SystemVariableDTO> selectionModel =
                (GridSingleSelectionModel<SystemVariableDTO>) getSelectionModel();
        selectionModel.setDeselectAllowed(false);
        getStyle().set(Style.USER_SELECT.value(), "none");
        system.subscribe(GlobalVariableEvent.REFRESH_ENTRY, refreshListener);
        system.subscribe(GlobalVariableEvent.ADD_NEW_VARIABLE_TO_GRID, addListener);
        system.subscribe(GlobalVariableEvent.REMOVED_ENTRY, removeListener);
    }

    Span renderName(SystemVariableDTO variable) {
        Span label = new Span(variable.getName());
        label.setClassName("pacos-unsaved-label", variable.getId() != null && modifiedIds.contains(variable.getId()));
        return label;
    }

    void setModifiedVariables(List<Integer> ids) {
        Set<Integer> next = Set.copyOf(ids);
        if (!next.equals(modifiedIds)) {
            Set<Integer> previous = modifiedIds;
            modifiedIds = next;
            items.stream()
                    .filter(item -> item.getId() != null
                            && previous.contains(item.getId()) != next.contains(item.getId()))
                    .forEach(getDataProvider()::refreshItem);
        }
    }

    void dispose() {
        system.unsubscribe(GlobalVariableEvent.REFRESH_ENTRY, refreshListener);
        system.unsubscribe(GlobalVariableEvent.ADD_NEW_VARIABLE_TO_GRID, addListener);
        system.unsubscribe(GlobalVariableEvent.REMOVED_ENTRY, removeListener);
    }

    private void removeEntry(SystemVariableDTO e) {
        items.remove(e);
        setItems(items);

        UISystem.getCurrent().getVariableManager().removeVariable(SYSTEM_SCOPE, SystemVariableToVariableMapper.map(e));
    }

    private void addItem(SystemVariableDTO e) {
        items.add(e);
        setItems(items);

        UISystem.getCurrent().getVariableManager().updateVariable(SYSTEM_SCOPE, SystemVariableToVariableMapper.map(e));
    }

    void selectVariable(Integer id) {
        items.stream().filter(item -> item.getId().equals(id)).findFirst()
                .ifPresentOrElse(this::select, this::deselectAll);
    }

    private void refreshEntry(SystemVariableDTO e) {
        items.stream().filter(item -> item.equals(e)).findFirst().ifPresent(item -> {
            item.setName(e.getName());
            item.setDescription(e.getDescription());
            item.setJs(e.getJs());
            getDataProvider().refreshItem(item);
        });

        UISystem.getCurrent().getVariableManager().updateVariable(SYSTEM_SCOPE, SystemVariableToVariableMapper.map(e));
    }
}


