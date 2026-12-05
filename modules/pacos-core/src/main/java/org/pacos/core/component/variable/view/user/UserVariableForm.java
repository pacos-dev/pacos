package org.pacos.core.component.variable.view.user;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.Objects;
import java.util.Set;

import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.shared.Registration;
import org.pacos.common.view.grid.decorator.BlurAndFocusDecorator;
import org.pacos.core.component.variable.dto.UserVariableCollectionDTO;
import org.pacos.core.component.variable.dto.UserVariableDTO;
import org.pacos.core.component.variable.system.user.UserVariableSystem;
import org.pacos.core.component.variable.view.grid.RemoveEvent;
import org.pacos.core.component.variable.view.grid.SaveEvent;
import org.pacos.core.component.variable.view.grid.VariableGrid;

public class UserVariableForm extends VerticalLayout {
    private final VariableGrid variableGrid;
    private final UserVariableCollectionDTO variableCollection;
    private List<RowState> baseline = List.of();
    private List<RowState> current = List.of();
    private long revision;
    private final List<Runnable> listeners = new ArrayList<>();

    public UserVariableForm(UserVariableSystem system, UserVariableCollectionDTO variableCollection) {
        this.variableGrid = new VariableGrid() {
            @Override
            public RemoveEvent onRemoveEvent() {
                return e -> markAsChanged();
            }

            @Override
            public SaveEvent onSaveEvent() {
                return e -> {
                    if (e.getId() == null && (e.getCurrentValue() == null || e.getCurrentValue().isEmpty())) {
                        e.setCurrentValue(e.getInitialValue());
                    }
                    getDataCommunicator().refresh(e);
                    markAsChanged();
                };
            }

            @Override
            public void onElemStateChange() {
                markAsChanged();
            }
        };
        this.variableGrid.configurator()
                .withCheckBoxColumn()
                .withNameColumn(true)
                .withInitValueColumn(true)
                .withCurrentValueColumn(true)
                .withButtonColumn();
        this.variableGrid.enableEditor(true);
        this.variableCollection = variableCollection;
        setVariables(system.getUserVariableProxy().loadVariables(variableCollection.getId()));
        add(variableGrid);

        BlurAndFocusDecorator.configureFor(variableGrid);
    }

    public List<UserVariableDTO> getVariables() {
        return this.variableGrid.getVariables();
    }

    /**
     * Set stored/saved collection. This will also replace current colection hash,
     * so no changes will be detected
     */
    public void setVariables(List<UserVariableDTO> collections) {
        this.variableGrid.setVariables(collections == null ? List.of() : collections);
        baseline = snapshot();
        current = baseline;
        notifyChange();
    }

    public boolean isDirty() {
        return !baseline.equals(current);
    }

    public long revision() {
        return revision;
    }

    public Registration addChangeListener(Runnable listener) {
        listeners.add(listener);
        return () -> listeners.remove(listener);
    }

    public boolean prepareSave() {
        var editor = variableGrid.getEditor();
        if (editor.isOpen()) {
            if (!editor.getBinder().isValid()) {
                return false;
            }
            editor.save();
            if (editor.isOpen()) {
                editor.closeEditor();
            }
        }
        markAsChanged();
        return true;
    }

    /**
     * Replace variable lists and calculate changes
     */
    public void modifyVariables(List<UserVariableDTO> variables) {
        variables.forEach(v -> v.setCollectionId(variableCollection.getId()));
        this.variableGrid.setVariables(variables);
        markAsChanged();
    }

    public void markAsChanged() {
        List<RowState> next = snapshot();
        if (!current.equals(next)) {
            current = next;
            revision++;
            notifyChange();
        }
    }

    private List<RowState> snapshot() {
        return getVariables().stream().map(RowState::of).toList();
    }

    void notifyMetadataChanged() {
        notifyChange();
    }

    private void notifyChange() {
        List.copyOf(listeners).forEach(Runnable::run);
    }

    private record RowState(UUID uuid, Integer id, boolean enabled, String name,
                            String initialValue, String currentValue) {
        static RowState of(UserVariableDTO row) {
            return new RowState(row.getUuid(), row.getId(), row.isEnabled(), row.getName(),
                    row.getInitialValue(), row.getCurrentValue());
        }
    }

    /**
     * Called when user made a change in plugin in the same time when panel is opened
     */
    public void refreshVariableChangesFromPlugin(UserVariableDTO variable) {
        if (Objects.equals(variable.getCollectionId(), variableCollection.getId())) {
            this.variableGrid.updateVariable(variable);
            markAsChanged();
        }
    }

    public Set<UserVariableDTO> getSelectedItems() {
        return variableGrid.getSelectedItems();
    }

    public void removeParam(UserVariableDTO userVariableDTO) {
        variableGrid.removeParam(userVariableDTO);
    }

    public boolean isEditorClosed() {
        return !variableGrid.getEditor().isOpen();
    }

    public VariableGrid getVariableGrid() {
        return variableGrid;
    }
}
