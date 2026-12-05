package org.pacos.common.view.grid;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.HashSet;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;

import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.Focusable;
import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.page.PendingJavaScriptResult;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.grid.editor.Editor;
import com.vaadin.flow.data.binder.Binder;
import com.vaadin.flow.function.ValueProvider;
import com.vaadin.flow.data.provider.ListDataProvider;
import com.vaadin.flow.shared.Registration;
import com.vaadin.flow.component.icon.VaadinIcon;
import org.pacos.base.utils.notification.NotificationUtils;

/**
 * Editable rows with explicit identities, footer actions and configurable columns.
 * Domain validation, row factories and persistence belong to the consumer.
 */
public final class PacosEditableGrid<T, K> extends Grid<T> {

    private static final String GRID_FOCUS_ATTRIBUTE = "data-pacos-grid-focus";

    private final transient EditableGridRows<T, K> rows;
    private final transient Supplier<T> factory;
    private final transient EditableGridColumns<T> columnPreferences;
    private Column<T> addRowColumn;
    private final List<T> providerItems = new ArrayList<>();
    private ListDataProvider<T> rowProvider;
    private final List<Consumer<EditableGridEvent<T, K>>> listeners = new ArrayList<>();
    private final Button addButton = new Button("Add new row", VaadinIcon.PLUS.create());
    private transient BooleanSupplier canAdd = () -> true;
    private transient Predicate<T> canEdit = row -> true;
    private transient Predicate<T> canRemove = row -> true;
    private boolean bufferedConfigured;
    private boolean footerInstalled;
    private int compactRowLimit = 12;
    private boolean pastePending;
    private long revision;
    private long pasteGeneration;
    private transient GridClipboardCodec<T> clipboardCodec;
    private transient Predicate<List<T>> pasteHandler = this::appendRows;
    private static final int MAX_CLIPBOARD_LENGTH = 2000;
    private static final String TEXT_INPUT_EXPRESSION = "event.composedPath().some(node => node instanceof HTMLElement && "
            + "(node.matches('input,textarea,[contenteditable=true],vaadin-text-field,"
            + "vaadin-text-area,vaadin-password-field,vaadin-number-field') || node.isContentEditable))";

    public PacosEditableGrid(Function<T, K> identity, Supplier<T> factory) {
        this.rows = new EditableGridRows<>(identity);
        this.factory = Objects.requireNonNull(factory, "factory");
        addClassName("pacos-editable-grid");
        setWidthFull();
        setMultiSort(false);
        setColumnReorderingAllowed(false);
        columnPreferences = new EditableGridColumns<>(this);
        addButton.addClassName("pacos-grid-add-row");
        addButton.setAriaLabel("Add new row");
        addButton.addClickListener(event -> addAndEditRow());
        configureClipboardFocus();
        addDetachListener(event -> {
            revision++;
            pasteGeneration++;
            pastePending = false;
            getElement().removeAttribute(GRID_FOCUS_ATTRIBUTE);
        });
        refreshRows();
    }

    private void configureClipboardFocus() {
        getElement().addEventListener("focusin", event -> {
            boolean textInput = event.getEventData().path(TEXT_INPUT_EXPRESSION).asBoolean(false);
            if (textInput) {
                getElement().removeAttribute(GRID_FOCUS_ATTRIBUTE);
            } else {
                getElement().setAttribute(GRID_FOCUS_ATTRIBUTE, "");
            }
        }).addEventData(TEXT_INPUT_EXPRESSION);
        getElement().addEventListener("focusout", event ->
                getElement().removeAttribute(GRID_FOCUS_ATTRIBUTE));
    }

    /** Requests keyboard focus after the active tab content has been rendered. */
    public void focusRows() {
        getElement().executeJs("""
                const grid = this;
                const previous = document.activeElement;
                requestAnimationFrame(() => {
                    if (!grid.isConnected || !grid.getClientRects().length
                            || (document.activeElement !== previous && document.activeElement !== document.body
                                && document.activeElement !== grid)) {
                        return;
                    }
                    const table = grid.shadowRoot?.querySelector('[role="treegrid"]');
                    if (table) {
                        table.focus({preventScroll: true});
                    } else {
                        grid.focus({preventScroll: true});
                    }
                });
                """);
    }

    /** Data columns are sortable and resizable by default. Renderer/action columns remain explicit. */
    @Override
    public Column<T> addColumn(ValueProvider<T, ?> valueProvider) {
        return super.addColumn(valueProvider).setSortable(true).setResizable(true);
    }

    /** Returns the current keyed column preferences, including hidden columns. */
    public EditableGridColumnLayout getColumnLayout() {
        return columnPreferences.snapshot();
    }

    /** Restores preferences without emitting a layout change or mutating rows. */
    public void applyColumnLayout(EditableGridColumnLayout layout) {
        columnPreferences.apply(layout, addRowColumn == null ? null : addRowColumn.getKey());
    }

    /** Subscribes to user presentation changes, separately from row mutation events. */
    public Registration addColumnLayoutChangeListener(Consumer<EditableGridColumnLayout> listener) {
        return columnPreferences.addListener(listener);
    }

    /**
     * Enables the optional visibility menu in the supplied permanent action column.
     * Install all keyed columns and the add-row footer before calling this method.
     */
    public void enableColumnVisibilityConfiguration(Column<T> actionColumn,
            Map<String, String> labels, Set<String> requiredKeys) {
        Set<String> required = new HashSet<>(requiredKeys);
        if (addRowColumn != null) {
            required.add(Objects.requireNonNull(addRowColumn.getKey(), "footer column key"));
        }
        actionColumn.setHeader(columnPreferences.configureVisibility(actionColumn, labels, required));
    }

    /** Installs the accessible add-row button in a footer of the first configured column. */
    public void installAddRowFooter() {
        if (getColumns().isEmpty()) {
            throw new IllegalStateException("Configure columns before installing the footer");
        }
        installAddRowFooter(getColumns().getFirst());
    }

    /** Installs the add-row action in a consumer-selected column. */
    public void installAddRowFooter(Column<T> column) {
        if (!getColumns().contains(column)) {
            throw new IllegalArgumentException("Footer column must belong to this grid");
        }
        if (footerInstalled) {
            return;
        }
        var footer = appendFooterRow();
        footer.getCell(column).setComponent(addButton);
        addRowColumn = column;
        footerInstalled = true;
        updateHeightPolicy();
    }

    /** Fits small tables to their rows; larger tables retain virtual scrolling. */
    public void setCompactRowLimit(int limit) {
        if (limit < 0) {
            throw new IllegalArgumentException("Compact row limit must not be negative");
        }
        compactRowLimit = limit;
        updateHeightPolicy();
    }

    private void updateHeightPolicy() {
        if (!footerInstalled) {
            return;
        }
        boolean compact = rows.snapshot().size() <= compactRowLimit && compactRowLimit > 0;
        setAllRowsVisible(compact);
        if (compact) {
            addClassName("pacos-editable-grid-compact");
        } else {
            removeClassName("pacos-editable-grid-compact");
        }
        if (compact) {
            setHeight(null);
        } else {
            setHeightFull();
        }
    }

    private void addAndEditRow() {
        if (!addRow()) {
            return;
        }
        T row = rows.snapshot().getLast();
        if (bufferedConfigured && isRowEditable(row)) {
            scrollToItem(row);
            getEditor().editItem(row);
            getColumns().stream().filter(Column::isVisible).map(Column::getEditorComponent)
                    .filter(Focusable.class::isInstance)
                    .findFirst().ifPresent(component -> ((Focusable<?>) component).focus());
        }
    }

    /** Loads rows without publishing user mutation events. */
    public void loadRows(List<T> values) {
        if (getEditor().isOpen()) {
            getEditor().cancel();
        }
        rows.replace(List.copyOf(values));
        revision++;
        refreshRows();
    }

    public List<T> rows() {
        return rows.snapshot();
    }

    public void setMutationPolicies(BooleanSupplier add, Predicate<T> edit, Predicate<T> remove) {
        Objects.requireNonNull(add, "add");
        Objects.requireNonNull(edit, "edit");
        Objects.requireNonNull(remove, "remove");
        canAdd = add;
        canEdit = edit;
        canRemove = remove;
        refreshPolicies();
    }

    public void refreshPolicies() {
        pasteGeneration++;
        pastePending = false;
        addButton.setEnabled(canAdd.getAsBoolean());
        getDataProvider().refreshAll();
    }

    /** Adds a real domain row, never a placeholder. */
    public boolean addRow() {
        if (!canAdd.getAsBoolean() || !commitPendingEdit() || !canAdd.getAsBoolean()) {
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
        if (row == null || !canRemove.test(row) || !commitPendingEdit()
                || rows.find(key) != row || !canRemove.test(row)) {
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
        Objects.requireNonNull(binder, "binder");
        Editor<T> editor = getEditor();
        editor.setBinder(binder);
        editor.setBuffered(true);
        bufferedConfigured = true;
        editor.addSaveListener(event -> rowEdited(event.getItem()));
        addItemDoubleClickListener(event -> {
            T item = event.getItem();
            if (isRowEditable(item) && commitPendingEdit()) {
                editor.editItem(item);
                Component component = event.getColumn() == null ? null : event.getColumn().getEditorComponent();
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

    /** Enables domain-specific serialization of selected rows and parsing of new rows. */
    public void setClipboardCodec(GridClipboardCodec<T> codec) {
        clipboardCodec = Objects.requireNonNull(codec, "codec");
        pasteGeneration++;
        pastePending = false;
    }

    /** Configures a domain-owned paste merge instead of the default append operation.
     * The handler runs under the UI lock after stale-result and focus checks.
     * It must use grid mutation methods and enforce its domain rules.
     */
    public void setPasteHandler(Function<List<T>, Boolean> handler) {
        Objects.requireNonNull(handler, "handler");
        pasteHandler = handler::apply;
        pasteGeneration++;
        pastePending = false;
    }

    /**
     * Copies the selected rows in registered order. Call only for a grid-owned command;
     * a caller handling a global shortcut must not steal a text field's selection.
     */
    public boolean copySelectedRows(boolean explicitCommand) {
        if (clipboardCodec == null || !canHandleClipboard(explicitCommand) || !isAttached()) {
            return false;
        }
        Set<K> selected = selectedKeys();
        List<T> values = rows.snapshot().stream().filter(row -> selected.contains(rows.key(row))).toList();
        if (values.isEmpty()) {
            return false;
        }
        UI ui = getUI().orElseThrow();
        CompletableFuture<Boolean> written = new CompletableFuture<>();
        try {
            getElement().executeJs(
                    "return Promise.resolve().then(() => navigator.clipboard.writeText($0))"
                            + ".then(() => true, () => false)", clipboardCodec.encode(values))
                    .then(Boolean.class, written::complete);
        } catch (RuntimeException exception) {
            NotificationUtils.error("Could not copy rows to clipboard");
            return false;
        }
        written.orTimeout(5, TimeUnit.SECONDS).whenComplete((success, error) ->
                ui.access(() -> notifyCopyResult(ui, values.size(), success, error)));
        return true;
    }

    private void notifyCopyResult(UI ui, int count, Boolean success, Throwable error) {
        if (!isAttached() || getUI().orElse(null) != ui) {
            return;
        }
        if (error == null && Boolean.TRUE.equals(success)) {
            NotificationUtils.success(count == 1 ? "Row copied to clipboard"
                    : count + " rows copied to clipboard");
        } else {
            NotificationUtils.error("Could not copy rows to clipboard");
        }
    }

    /** Reads clipboard asynchronously. Stale results are rejected after a reload or detach. */
    public CompletionStage<Boolean> pasteRows(boolean explicitCommand) {
        if (clipboardCodec == null || !canHandleClipboard(explicitCommand)
                || !canAdd.getAsBoolean() || pastePending || !isAttached()) {
            return CompletableFuture.completedFuture(false);
        }
        UI ui = getUI().orElseThrow();
        long token = revision;
        long request = ++pasteGeneration;
        GridClipboardCodec<T> codec = clipboardCodec;
        Predicate<List<T>> handler = pasteHandler;
        pastePending = true;
        CompletableFuture<Boolean> outcome = new CompletableFuture<>();
        CompletableFuture<String> read;
        try {
            read = readClipboard();
        } catch (RuntimeException exception) {
            pastePending = false;
            return CompletableFuture.failedFuture(exception);
        }
        PasteRequest<T> context = new PasteRequest<>(ui, token, request, codec, handler, explicitCommand, outcome);
        read.orTimeout(5, TimeUnit.SECONDS).whenComplete((value, error) -> {
            try {
                ui.access(() -> completePaste(context, value, error));
            } catch (RuntimeException exception) {
                outcome.completeExceptionally(exception);
            }
        });
        return outcome;
    }

    private record PasteRequest<T>(UI ui, long revision, long generation, GridClipboardCodec<T> codec,
                                   Predicate<List<T>> handler, boolean explicitCommand,
                                   CompletableFuture<Boolean> outcome) {
    }

    private void completePaste(PasteRequest<T> request, String value, Throwable error) {
        if (request.generation() != pasteGeneration) {
            request.outcome().complete(false);
            return;
        }
        pastePending = false;
        if (revision != request.revision() || !isAttached() || getUI().orElse(null) != request.ui()) {
            request.outcome().complete(false);
            return;
        }
        if (error != null) {
            request.outcome().completeExceptionally(error);
            return;
        }
        try {
            boolean pasted = canHandleClipboard(request.explicitCommand())
                    && canAdd.getAsBoolean() && request.handler().test(request.codec().decode(value));
            if (pasted) {
                NotificationUtils.success("Rows pasted from clipboard");
            }
            request.outcome().complete(pasted);
        } catch (RuntimeException exception) {
            request.outcome().completeExceptionally(exception);
        }
    }

    private CompletableFuture<String> readClipboard() {
        CompletableFuture<String> result = new CompletableFuture<>();
        PendingJavaScriptResult pending = getElement().executeJs(
                "return navigator.clipboard.readText().then(value => {"
                        + "if (value.length > $0) throw new Error('Clipboard content exceeds limit');"
                        + "return value; });", MAX_CLIPBOARD_LENGTH);
        pending.then(String.class, result::complete);
        return result;
    }

    /** Adds parsed rows as one validated identity batch and emits each successful addition. */
    public boolean appendRows(List<T> values) {
        List<T> incoming = List.copyOf(values);
        if (incoming.isEmpty() || !canAdd.getAsBoolean() || !commitPendingEdit() || !canAdd.getAsBoolean()) {
            return false;
        }
        rows.append(incoming);
        refreshRows();
        incoming.forEach(row -> emit(EditableGridEvent.Kind.ADDED, row));
        return true;
    }

    /** Removes selected rows only when every selected row is permitted to be removed. */
    public boolean deleteSelectedRows(boolean explicitCommand) {
        if (!canHandleClipboard(explicitCommand) || !commitPendingEdit()) {
            return false;
        }
        Set<K> selected = selectedKeys();
        List<T> targets = rows.snapshot().stream().filter(row -> selected.contains(rows.key(row))).toList();
        if (targets.isEmpty() || !targets.stream().allMatch(canRemove)) {
            return false;
        }
        targets.forEach(row -> rows.remove(rows.key(row)));
        refreshRows();
        targets.forEach(row -> emit(EditableGridEvent.Kind.REMOVED, row));
        return true;
    }

    private boolean canHandleClipboard(boolean explicitCommand) {
        return !getEditor().isOpen() && (explicitCommand || getElement().hasAttribute(GRID_FOCUS_ATTRIBUTE));
    }

    private Set<K> selectedKeys() {
        return getSelectedItems().stream().map(rows::key).collect(Collectors.toSet());
    }

    public Registration addMutationListener(Consumer<EditableGridEvent<T, K>> listener) {
        Objects.requireNonNull(listener, "listener");
        Consumer<EditableGridEvent<T, K>> subscription = listener::accept;
        listeners.add(subscription);
        return () -> listeners.remove(subscription);
    }

    private void refreshRows() {
        Set<K> selected = selectedKeys();
        providerItems.clear();
        providerItems.addAll(rows.snapshot());
        if (rowProvider == null) {
            rowProvider = new ListDataProvider<>(providerItems) {
                @Override
                public Object getId(T item) {
                    return rows.key(item);
                }
            };
            setDataProvider(rowProvider);
        } else {
            rowProvider.refreshAll();
        }
        updateHeightPolicy();
        rows.snapshot().stream().filter(row -> selected.contains(rows.key(row))).forEach(this::select);
    }

    private void emit(EditableGridEvent.Kind kind, T row) {
        revision++;
        EditableGridEvent<T, K> event = new EditableGridEvent<>(kind, rows.key(row), row);
        List.copyOf(listeners).forEach(listener -> listener.accept(event));
    }
}
