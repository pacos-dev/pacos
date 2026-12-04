package org.pacos.common.view.grid;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;

import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.Focusable;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.grid.editor.Editor;
import com.vaadin.flow.data.binder.Binder;
import com.vaadin.flow.data.provider.ListDataProvider;
import com.vaadin.flow.shared.Registration;
import org.pacos.base.utils.component.ButtonUtils;

/**
 * Editable rows with explicit identities, footer actions and configurable columns.
 * Domain validation, row factories and persistence belong to the consumer.
 */
public final class PacosEditableGrid<T, K> extends Grid<T> {

    private final EditableGridRows<T, K> rows;
    private final Supplier<T> factory;
    private final List<Consumer<EditableGridEvent<T, K>>> listeners = new ArrayList<>();
    private final Button addButton = new ButtonUtils("Add new row").asNeutral();
    private BooleanSupplier canAdd = () -> true;
    private Predicate<T> canEdit = row -> true;
    private Predicate<T> canRemove = row -> true;
    private boolean bufferedConfigured;

    public PacosEditableGrid(Function<T, K> identity, Supplier<T> factory) {
        this.rows = new EditableGridRows<>(identity);
        this.factory = Objects.requireNonNull(factory, "factory");
        addClassName("pacos-editable-grid");
        addButton.addClassName("pacos-grid-add-row");
        addButton.setAriaLabel("Add new row");
        addButton.addClickListener(event -> addRow());
        refreshRows();
    }

    /** Installs the accessible add-row button in a footer of the first configured column. */
    public void installAddRowFooter() {
        if (getColumns().isEmpty()) {
            throw new IllegalStateException("Configure columns before installing the footer");
        }
        if (addButton.getParent().isPresent()) {
            return;
        }
        var footer = appendFooterRow();
        var columns = getColumns();
        footer.getCell(columns.getFirst()).setComponent(addButton);
    }

    /** Loads rows without publishing user mutation events. */
    public void loadRows(List<T> values) {
        if (getEditor().isOpen()) {
            getEditor().cancel();
        }
        rows.replace(List.copyOf(values));
        refreshRows();
    }

    public List<T> rows() {
        return rows.snapshot();
    }

    public void setMutationPolicies(BooleanSupplier add, Predicate<T> edit, Predicate<T> remove) {
        canAdd = Objects.requireNonNull(add, "add");
        canEdit = Objects.requireNonNull(edit, "edit");
        canRemove = Objects.requireNonNull(remove, "remove");
        refreshPolicies();
    }

    public void refreshPolicies() {
        addButton.setEnabled(canAdd.getAsBoolean());
        getDataProvider().refreshAll();
    }

    /** Adds a real domain row, never a placeholder. */
    public boolean addRow() {
        if (!canAdd.getAsBoolean() || !commitPendingEdit()) {
            return false;
        }
        T row = Objects.requireNonNull(factory.get(), "new row");
        rows.add(row);
        refreshRows();
        emit(EditableGridEvent.Kind.ADDED, row);
        return true;
    }

    public boolean removeRow(K key) {
        T row = rows.find(key);
        if (row == null || !canRemove.test(row) || !commitPendingEdit()) {
            return false;
        }
        rows.remove(key);
        refreshRows();
        emit(EditableGridEvent.Kind.REMOVED, row);
        return true;
    }

    /** For cell editors: invoke once after a successful user mutation. */
    public boolean rowEdited(T row) {
        K key = rows.key(row);
        if (rows.find(key) != row || !canEdit.test(row)) {
            return false;
        }
        emit(EditableGridEvent.Kind.EDITED, row);
        return true;
    }

    /** Allows the consumer to check permissions before applying a cell mutation. */
    public boolean isRowEditable(T row) {
        return rows.find(rows.key(row)) == row && canEdit.test(row);
    }

    /** Configures Vaadin buffered row editing. Columns and bindings remain consumer-owned. */
    public void configureBufferedEditor(Binder<T> binder) {
        if (bufferedConfigured) {
            throw new IllegalStateException("Buffered editor already configured");
        }
        bufferedConfigured = true;
        Editor<T> editor = getEditor();
        editor.setBinder(Objects.requireNonNull(binder, "binder"));
        editor.setBuffered(true);
        editor.addSaveListener(event -> rowEdited(event.getItem()));
        addItemDoubleClickListener(event -> {
            T item = event.getItem();
            if (isRowEditable(item) && commitPendingEdit()) {
                editor.editItem(item);
                Component component = event.getColumn().getEditorComponent();
                if (component instanceof Focusable<?> focusable) {
                    focusable.focus();
                }
            }
        });
    }

    /** A failed validation leaves the editor open and prevents the enclosing operation. */
    public boolean commitPendingEdit() {
        Editor<T> editor = getEditor();
        return !editor.isOpen() || (isRowEditable(editor.getItem()) && editor.save());
    }

    public Registration addMutationListener(Consumer<EditableGridEvent<T, K>> listener) {
        Objects.requireNonNull(listener, "listener");
        Consumer<EditableGridEvent<T, K>> subscription = listener::accept;
        listeners.add(subscription);
        return () -> listeners.remove(subscription);
    }

    private void refreshRows() {
        ListDataProvider<T> provider = new ListDataProvider<>(rows.snapshot()) {
            @Override
            public Object getId(T item) {
                return rows.key(item);
            }
        };
        setDataProvider(provider);
    }

    private void emit(EditableGridEvent.Kind kind, T row) {
        EditableGridEvent<T, K> event = new EditableGridEvent<>(kind, rows.key(row), row);
        List.copyOf(listeners).forEach(listener -> listener.accept(event));
    }
}
