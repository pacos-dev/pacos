package org.pacos.core.component.variable.view.user;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.shared.Registration;
import org.pacos.common.view.grid.EditableGridEvent;
import org.pacos.common.view.grid.PacosEditableGrid;
import org.pacos.core.component.variable.dto.UserVariableCollectionDTO;
import org.pacos.core.component.variable.dto.UserVariableDTO;
import org.pacos.core.component.variable.system.user.UserVariableSystem;

public class UserVariableForm extends VerticalLayout {
    private final PacosEditableGrid<UserVariableDTO, UUID> variableGrid;
    private final UserVariableCollectionDTO variableCollection;
    private transient List<RowState> baseline = List.of();
    private transient List<RowState> current = List.of();
    private long revision;
    private final List<Runnable> listeners = new ArrayList<>();

    public UserVariableForm(UserVariableSystem system, UserVariableCollectionDTO variableCollection) {
        this(variableCollection, system.getUserVariableProxy().loadVariables(variableCollection.getId()));
    }

    UserVariableForm(UserVariableCollectionDTO variableCollection, List<UserVariableDTO> rows) {
        this.variableCollection = variableCollection;
        variableGrid = new PacosEditableGrid<>(UserVariableDTO::getUuid, this::newVariable);
        UserVariableGridConfiguration.configure(variableGrid);
        variableGrid.setClipboardCodec(new UserVariableClipboardCodec());
        variableGrid.setPasteHandler(this::mergePastedVariables);
        variableGrid.addMutationListener(this::onMutation);
        setVariables(rows);
        setSizeFull();
        addClassName("pacos-editable-grid-container");
        setPadding(false);
        add(variableGrid);
    }

    private UserVariableDTO newVariable() {
        UserVariableDTO row = new UserVariableDTO();
        row.setCollectionId(variableCollection.getId());
        row.setName("");
        row.setInitialValue("");
        row.setCurrentValue("");
        return row;
    }

    private void onMutation(EditableGridEvent<UserVariableDTO, UUID> event) {
        if (event.kind() == EditableGridEvent.Kind.EDITED) {
            UserVariableDTO row = event.row();
            if (row.getId() == null && (row.getCurrentValue() == null || row.getCurrentValue().isEmpty())) {
                row.setCurrentValue(row.getInitialValue());
                variableGrid.getDataProvider().refreshItem(row);
            }
        }
        markAsChanged();
    }

    /** Merges clipboard values by name, retaining the identity and initial value of existing rows. */
    boolean mergePastedVariables(List<UserVariableDTO> incoming) {
        if (incoming.isEmpty() || incoming.stream().anyMatch(row -> !validName(row.getName()))
                || !variableGrid.commitPendingEdit()) {
            return false;
        }
        for (UserVariableDTO row : incoming) {
            var existing = variableGrid.rows().stream()
                    .filter(value -> row.getName().equalsIgnoreCase(value.getName())).findFirst();
            if (existing.isPresent()) {
                UserVariableDTO target = existing.orElseThrow();
                target.setCurrentValue(row.getCurrentValue());
                target.setEnabled(true);
                variableGrid.rowEdited(target);
                variableGrid.getDataProvider().refreshItem(target);
            } else {
                row.setCollectionId(variableCollection.getId());
                variableGrid.appendRows(List.of(row));
            }
        }
        return true;
    }

    public boolean isValid() {
        List<UserVariableDTO> rows = variableGrid.rows();
        return rows.stream().allMatch(row -> validName(row.getName()))
                && rows.stream().map(row -> row.getName().toLowerCase(Locale.ROOT)).distinct().count() == rows.size();
    }

    private boolean validName(String name) {
        return name != null && !name.isBlank() && name.length() <= 255;
    }

    public List<UserVariableDTO> getVariables() {
        return variableGrid.rows();
    }

    /**
     * Replaces the persisted baseline without marking the document dirty.
     */
    public void setVariables(List<UserVariableDTO> collections) {
        variableGrid.loadRows(collections == null ? List.of() : collections);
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
        if (!variableGrid.commitPendingEdit()) {
            return false;
        }
        markAsChanged();
        return true;
    }

    /**
     * Replace variable lists and calculate changes
     */
    public void modifyVariables(List<UserVariableDTO> variables) {
        variables.forEach(v -> v.setCollectionId(variableCollection.getId()));
        variableGrid.loadRows(variables);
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
            variableGrid.rows().stream()
                    .filter(row -> row.getId() != null && Objects.equals(row.getId(), variable.getId()))
                    .forEach(row -> {
                        row.setEnabled(variable.isEnabled());
                        variableGrid.rowEdited(row);
                        variableGrid.getDataProvider().refreshItem(row);
                    });
        }
    }

    public Set<UserVariableDTO> getSelectedItems() {
        return variableGrid.getSelectedItems();
    }

    public void removeParam(UserVariableDTO userVariableDTO) {
        variableGrid.removeRow(userVariableDTO.getUuid());
    }

    public boolean isEditorClosed() {
        return !variableGrid.getEditor().isOpen();
    }

    public PacosEditableGrid<UserVariableDTO, UUID> getVariableGrid() {
        return variableGrid;
    }
}
