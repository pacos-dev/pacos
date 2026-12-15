# PacosEditableGrid

Package: `org.pacos.common.view.grid`

A Vaadin `Grid<T>` with stable row identities, explicit mutations, buffered or inline editing, clipboard commands and optional column preferences. Persistence and domain validation remain in the consumer.

## 1. Minimal implementation

The examples use a mutable row with an immutable editor identity. A persisted database ID may be assigned later; it must not replace the identity while the row is registered.

```java
import java.util.UUID;

import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class ParameterRow {
    private final UUID key = UUID.randomUUID();
    private String name = "";
    private String value = "";
    private String description = "";
    private boolean enabled = true;
}
```

```java
import org.pacos.common.view.grid.PacosEditableGrid;

var grid = new PacosEditableGrid<>(ParameterRow::getKey, ParameterRow::new);
var name = grid.addColumn(ParameterRow::getName).setHeader("Name");
grid.addColumn(ParameterRow::getValue).setHeader("Value");
grid.installAddRowFooter(name);
grid.loadRows(initialRows);
layout.add(grid);
```

This example creates and removes rows programmatically; configure an editor (section 3 or 4) to edit their values.

| Setting | Default |
| --- | --- |
| Width | 100% |
| Data columns added with ValueProvider | Sortable, resizable |
| Renderer columns | Explicit comparator, sorting and sizing |
| Initial sort | None |
| Multi-column sort | Disabled |
| Column reordering | Disabled |
| Visibility menu | Not installed |
| Add-row footer | Not installed |
| Compact row limit, with footer installed | 12 |
| Mutation policies | Allow add/edit/remove |
| Clipboard | Not configured |
| Built-in filter field | None |

Use ordinary Vaadin column methods to override defaults:

```java
grid.setMultiSort(true);
grid.setColumnReorderingAllowed(true);
grid.addColumn(ParameterRow::getDescription)
        .setHeader("Description")
        .setSortable(false)
        .setResizable(false);
```

## 2. Row storage, mutations and sizing

```java
grid.addRow();                         // Factory creates a real row
grid.appendRows(importedRows);         // Batch of new identities
grid.removeRow(existingRow.getKey());
List<ParameterRow> rows = grid.rows(); // Registration order, not visual sort order
grid.loadRows(reloadedRows);           // Replace data without mutation events
```

`rows()` returns an unmodifiable list of mutable row references, not a deep copy. The identity function must return a unique, non-null, immutable key. Do not use editable names or mutable equals/hashCode as keys. Duplicate identities in a load or append are rejected. Keep the grid-owned data provider: do not replace it using inherited `setItems` or `setDataProvider`; doing so bypasses the row registry. The provider is retained when rows change, preserving its configuration.

```java
Registration registration = grid.addMutationListener(event -> {
    switch (event.kind()) {
        case ADDED -> onRowAdded(event.key(), event.row());
        case EDITED -> onRowEdited(event.key(), event.row());
        case REMOVED -> onRowRemoved(event.key(), event.row());
    }
});

// When the owning editor is definitively disposed:
registration.remove();
```

The event carries the registered key and row reference. Loading emits no mutation event and cancels an open buffered editor. Appending emits an ADDED event for each added row. Sorting, column reordering, resizing and visibility changes are presentation operations, not data mutations.

### Footer and height

```java
grid.installAddRowFooter(name); // Only once, after creating columns
grid.setCompactRowLimit(20);    // Small lists fit their content
// grid.setCompactRowLimit(0); // Always use full-height virtual scrolling
```

The footer button adds a real row, not a sentinel. With an installed footer, small lists use all-rows-visible mode; larger lists use full height and virtual scrolling, with the footer at the grid edge. Use a height-constrained parent with the shared CSS class `pacos-editable-grid-container`. Compact grids retain their natural height until the available space is exhausted, then shrink to fit the parent. The intended scrolling surface is Vaadin's internal table, whose native header and footer are sticky; the parent itself must not scroll. The row-count threshold controls rendering/virtualization, not the available viewport height. Verify scrolling and footer visibility on the supported Vaadin version in a browser.

```java
var container = new VerticalLayout(grid);
container.setSizeFull();
container.setPadding(false);
container.addClassName("pacos-editable-grid-container");
```

When clicked, the footer also attempts to open the buffered editor, scroll to the new row and focus the first visible focusable editor component. Calling `addRow()` directly only adds the row.

## 3. Buffered row editor

Configure column components and the Binder before enabling editing.

```java
import com.vaadin.flow.component.textfield.TextField;
import com.vaadin.flow.data.binder.Binder;
import com.vaadin.flow.data.validator.StringLengthValidator;

var grid = new PacosEditableGrid<>(ParameterRow::getKey, ParameterRow::new);
var name = grid.addColumn(ParameterRow::getName).setHeader("Name");
var value = grid.addColumn(ParameterRow::getValue).setHeader("Value");

var binder = new Binder<>(ParameterRow.class);
var nameField = new TextField();
nameField.setWidthFull();
binder.forField(nameField)
        .asRequired("Name is required")
        .withValidator(new StringLengthValidator("Max length 255", 1, 255))
        .withValidator(text -> grid.rows().stream()
                .filter(row -> row != grid.getEditor().getItem())
                .noneMatch(row -> text.equalsIgnoreCase(row.getName())),
                "Name is already in use")
        .bind(ParameterRow::getName, ParameterRow::setName);
name.setEditorComponent(nameField);

var valueField = new TextField();
valueField.setWidthFull();
binder.forField(valueField)
        .bind(ParameterRow::getValue, ParameterRow::setValue);
value.setEditorComponent(valueField);

grid.configureBufferedEditor(binder);
grid.installAddRowFooter(name);
grid.loadRows(initialRows);
```

The common component installs double-click editing, commits a previous pending edit before switching rows and emits EDITED on editor save. It does not install Enter/Escape bindings; the consumer can do so:

```java
for (var field : List.of(nameField, valueField)) {
    field.getElement().addEventListener("keydown", event -> grid.commitPendingEdit())
            .setFilter("event.code === 'Enter' || event.code === 'NumpadEnter'");
    field.getElement().addEventListener("keydown", event -> grid.getEditor().cancel())
            .setFilter("event.code === 'Escape'");
}
```

Before saving a document, changing the active editor or performing a domain operation:

```java
if (!grid.commitPendingEdit()) {
    return false;
}
return validateCollection(grid.rows());
```

An invalid pending edit stays open. Collection-level validation is separate: for example, an added blank row may not yet have an open editor and must still be rejected by the document's save validation.

## 4. Inline editor (component renderer)

Suitable for HTTP headers, query parameters or small settings forms. No buffered Binder is required for these cells.

```java
import com.vaadin.flow.component.checkbox.Checkbox;
import com.vaadin.flow.component.textfield.TextField;
import com.vaadin.flow.data.renderer.ComponentRenderer;
import com.vaadin.flow.data.value.ValueChangeMode;

grid.addColumn(new ComponentRenderer<Checkbox, ParameterRow>(row -> {
    var field = new Checkbox(row.isEnabled());
    field.setEnabled(grid.isRowEditable(row));
    field.addValueChangeListener(event -> {
        if (event.isFromClient() && grid.isRowEditable(row)) {
            row.setEnabled(event.getValue());
            grid.rowEdited(row);
        }
    });
    return field;
})).setHeader("Enabled")
        .setComparator(ParameterRow::isEnabled)
        .setSortable(true)
        .setWidth("80px")
        .setFlexGrow(0);

var value = grid.addColumn(new ComponentRenderer<TextField, ParameterRow>(row -> {
    var field = new TextField();
    field.setWidthFull();
    field.setValue(row.getValue());
    field.setReadOnly(!grid.isRowEditable(row));
    field.setValueChangeMode(ValueChangeMode.EAGER);
    field.addValueChangeListener(event -> {
        if (event.isFromClient() && grid.isRowEditable(row)) {
            row.setValue(event.getValue());
            grid.rowEdited(row);
        }
    });
    return field;
})).setHeader("Value")
        .setComparator(ParameterRow::getValue)
        .setSortable(true)
        .setResizable(true);
```

For inline cells, check permission **before** mutation and call `rowEdited` once after applying the value. `rowEdited` validates registration and policy but cannot undo a mutation already made by the caller. Refresh the affected item explicitly if other columns depend on its value. Do not emit a second EDITED event for the buffered editor's save listener.

### Delete action

```java
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.icon.VaadinIcon;

var action = grid.addColumn(new ComponentRenderer<Button, ParameterRow>(row -> {
    var button = new Button(VaadinIcon.TRASH.create(),
            event -> grid.removeRow(row.getKey()));
    button.setAriaLabel("Remove parameter");
    return button;
})).setKey("action")
        .setWidth("56px")
        .setFlexGrow(0)
        .setSortable(false)
        .setResizable(false);
```

## 5. Permissions and read-only views

```java
grid.setMutationPolicies(
        () -> permissions.canCreate(),
        row -> permissions.canEdit(row),
        row -> permissions.canDelete(row)
);
grid.refreshPolicies();
```

The grid checks these predicates on supported mutation operations. Add/remove also attempt to commit a pending buffered edit. Batch deletion rejects the entire selection if any selected row cannot be removed.

```java
grid.setMutationPolicies(() -> false, row -> false, row -> false);
grid.refreshPolicies();
```

The consumer still owns authorization at the persistence boundary. Renderer controls should reflect policy changes and recheck them in callbacks. Programmatic loading is not restricted by user mutation policies.

## 6. Optional column preferences

Install all supported columns, including optional hidden columns, with persistent string keys. Do not derive keys from translated headers. For simple two-column grids, omit this section entirely.

```java
var grid = new PacosEditableGrid<>(ParameterRow::getKey, ParameterRow::new);
var name = grid.addColumn(ParameterRow::getName)
        .setHeader("Name").setKey("name");
grid.addColumn(ParameterRow::getValue)
        .setHeader("Value").setKey("value").setWidth("220px");
grid.addColumn(ParameterRow::getDescription)
        .setHeader("Description").setKey("description").setVisible(false);
var action = grid.addColumn(new ComponentRenderer<Button, ParameterRow>(row ->
        new Button(VaadinIcon.TRASH.create(), event -> grid.removeRow(row.getKey()))))
        .setKey("action").setWidth("56px").setFlexGrow(0);

grid.installAddRowFooter(name);
grid.setMultiSort(true);                   // Independent opt-in
grid.setColumnReorderingAllowed(true);     // Independent opt-in
grid.enableColumnVisibilityConfiguration(
        action,
        Map.of("name", "Name", "value", "Value", "description", "Description"),
        Set.of("name")
);
```

The visibility menu occupies the action column header. The action column is frozen to the end and protected against hiding; its width is preserved by normalization. Required keys cannot be hidden through the menu or restored layout. The footer column is automatically included in required keys when the footer was installed before enabling visibility configuration. These protections are part of the optional configuration mechanism, not restrictions on direct inherited Vaadin column setters.

### Save and restore

```java
import org.pacos.common.view.grid.EditableGridColumnLayout;
import org.pacos.common.view.grid.EditableGridColumnLayout.ColumnState;

EditableGridColumnLayout defaults = grid.getColumnLayout();

var saved = new EditableGridColumnLayout(List.of(
        new ColumnState("name", true, "180px"),
        new ColumnState("description", true, "260px"),
        new ColumnState("value", true, "220px"),
        new ColumnState("action", true, "56px")
));

grid.applyColumnLayout(saved);
```

`EditableGridColumnLayout` is an immutable list of column states in display order; each state contains key, visibility and configured CSS width. It does not store sort order, filters or flex-grow. Widths remain subject to Vaadin layout behavior. Unknown keys are ignored; duplicate saved keys use the first entry; missing columns retain their current configuration and are appended. Capture initial defaults before restoring preferences if the module needs a reset operation.

The preferences service below represents consumer-owned persistence, not a class supplied by pacos-common:

```java
preferences.load(userId, "request.headers")
        .ifPresent(grid::applyColumnLayout);

Registration layoutRegistration = grid.addColumnLayoutChangeListener(layout ->
        preferences.save(userId, "request.headers", layout));

// Reset without triggering a user-layout event:
grid.applyColumnLayout(defaults);
preferences.save(userId, "request.headers", grid.getColumnLayout());
```

The listener receives the layout directly, not an event wrapper. User reorder, resize and visibility-menu changes publish snapshots; `applyColumnLayout` does not. Direct programmatic Vaadin setters do not publish this custom event. Register the listener after all columns have keys. Keep separate preference scopes for different grid kinds (e.g. Params and Headers). Remove the registration on final disposal. The component does not write preferences to a database or synchronize separate grid instances.

## 7. Clipboard and keyboard operations

Select a Vaadin selection mode, or use the existing `GridMultiSelectExtension.extend(grid)` for desktop-style selection. Do not register both a window command and a competing handler for the same shortcut.

Example codec using the existing PacOS parameter text format:

```java
import org.pacos.common.view.grid.GridClipboardCodec;
import org.pacos.common.view.param.Param;
import org.pacos.common.view.param.ParamParser;

grid.setSelectionMode(Grid.SelectionMode.MULTI);
grid.setClipboardCodec(new GridClipboardCodec<ParameterRow>() {
    @Override
    public String encode(List<ParameterRow> rows) {
        return ParamParser.mapToString(rows.stream()
                .map(row -> new Param(row.getName(), row.getValue(), row.isEnabled()))
                .toList());
    }

    @Override
    public List<ParameterRow> decode(String text) {
        return ParamParser.mapFromString(text).stream().map(param -> {
            var row = new ParameterRow();
            row.setName(param.getName());
            row.setValue(param.getValue());
            return row;
        }).toList();
    }
});
```

Default paste appends new rows, each with a fresh identity. The format is consumer-defined; the example reuses the existing parser rather than providing general JSON support.

```java
// Window shortcuts (require grid focus):
grid.copySelectedRows(false);
grid.pasteRows(false);
grid.deleteSelectedRows(false);

// Explicit toolbar or menu commands:
grid.copySelectedRows(true);
grid.pasteRows(true).whenComplete((pasted, error) -> {
    if (error != null) {
        handleClipboardFailure(error);
    } else if (Boolean.TRUE.equals(pasted)) {
        showPasteSuccess();
    }
});
```

To make window shortcuts available immediately after activating a document, override its optional focus hook:

```java
@Override
public void focusContent() {
    grid.focusRows();
}
```

The workbench invokes this after user activation of a tab header, including clicking the already active tab. Programmatic selection from an external navigation grid preserves its focus. Both modes reject clipboard operations while a buffered editor is open. The non-explicit mode additionally requires the grid's dedicated keyboard-focus marker (tracked through focusin/focusout; text inputs are excluded). Inline text editors may need additional shortcut routing to avoid intercepting native text selection. Copy returns whether the browser request was initiated, not whether the clipboard write succeeded. The shared grid shows a single success notification with the number of copied rows after confirmed browser success, or an error on rejection/timeout (five seconds). Successful paste shows a success notification after the domain handler accepts the mutation; the caller owns reporting exceptional paste completion. Paste is asynchronous, requires an attached UI, uses the browser Clipboard API and rejects a stale result after grid mutation, reload, detach or codec/handler replacement. Both operations delegate to the shared [ClipboardManager](../../../docs/clipboard-manager.md). Input is limited to 2,000 JavaScript string units and read timeout is five seconds; writes are not restricted by the inbound limit. Do not block on the returned stage under the Vaadin UI lock.

### Merge instead of append

Variables often require updating an existing name instead of creating duplicates. The handler executes after asynchronous clipboard checks under the UI lock. This example prevalidates the names and edit policies before applying changes:

```java
grid.setPasteHandler(incoming -> {
    if (incoming.isEmpty() || !grid.commitPendingEdit()) {
        return false;
    }

    Map<String, ParameterRow> existing = new LinkedHashMap<>();
    grid.rows().forEach(row -> existing.put(
            row.getName().toLowerCase(Locale.ROOT), row));

    if (incoming.stream().anyMatch(row -> row.getName().isBlank()
            || row.getName().length() > 255)) {
        return false;
    }

    for (var row : incoming) {
        var target = existing.get(row.getName().toLowerCase(Locale.ROOT));
        if (target != null && !grid.isRowEditable(target)) {
            return false;
        }
    }

    for (var row : incoming) {
        String key = row.getName().toLowerCase(Locale.ROOT);
        var target = existing.get(key);
        if (target == null) {
            if (!grid.appendRows(List.of(row))) {
                return false;
            }
            existing.put(key, row);
        } else {
            target.setValue(row.getValue());
            target.setEnabled(true);
            grid.rowEdited(target);
            grid.getDataProvider().refreshItem(target);
        }
    }
    return true;
});
```

A custom merge must enforce domain validation, preserve existing identities and publish mutations through the grid. It is not automatically transactional; if atomic merges are necessary, plan and validate the full batch before applying it, with an appropriate domain rollback strategy. The shared component checks add permission before invoking the handler.

## 8. Document lifecycle

Track document changes from mutation events, not from CSS, column preferences or hash-code sums. The following fragment belongs inside a consumer-owned `EditorDocument` adapter; the baseline, revision and persistence implementation are consumer-owned.

```java
@Override
public CompletionStage<Boolean> prepare() {
    return CompletableFuture.completedFuture(grid.commitPendingEdit());
}

@Override
public CompletionStage<Boolean> preSave() {
    return CompletableFuture.completedFuture(validateCollection(grid.rows()));
}
```

Use immutable value snapshots for dirty detection:

```java
record RowState(UUID key, String name, String value, String description, boolean enabled) {
    static RowState of(ParameterRow row) {
        return new RowState(row.getKey(), row.getName(), row.getValue(),
                row.getDescription(), row.isEnabled());
    }
}

// Inside the document/form:
List<RowState> snapshot() {
    return grid.rows().stream().map(RowState::of).toList();
}

void onMutation() {
    var next = snapshot();
    if (!current.equals(next)) {
        current = next;
        revision++;
        notifyDocumentListeners();
    }
}

boolean isDirty() {
    return !baseline.equals(current);
}
```

Register `grid.addMutationListener(event -> onMutation())`. After a successful save, reload authoritative rows and replace baseline/current together. Do not increment document revision just because a successful save changes database metadata. Persist only after validation; do not mark a document clean if persistence fails. A save may return a committed warning if subsequent UI synchronization fails.

## 9. Implementation map and tests

| Class | Responsibility |
| --- | --- |
| `PacosEditableGrid<T, K>` | Public API, editor integration, row mutations and clipboard |
| `EditableGridRows<T, K>` | Ordered identity-based row storage |
| `EditableGridEvent<T, K>` | ADDED / REMOVED / EDITED notification |
| `GridClipboardCodec<T>` | Domain clipboard serialization |
| `EditableGridColumnLayout` | Immutable preference snapshot |
| `EditableGridColumnPolicy` | Normalize saved preferences |
| `EditableGridColumns<T>` | Vaadin column integration, menu and preference listeners |

Tests: [PacosEditableGridTest](../src/test/java/org/pacos/common/view/grid/PacosEditableGridTest.java), [EditableGridColumnPolicyTest](../src/test/java/org/pacos/common/view/grid/EditableGridColumnPolicyTest.java), [EditableGridRowsTest](../src/test/java/org/pacos/common/view/grid/EditableGridRowsTest.java).

First internal consumer: [UserVariableForm](../../pacos-core/src/main/java/org/pacos/core/component/variable/view/user/UserVariableForm.java), [UserVariableGridConfiguration](../../pacos-core/src/main/java/org/pacos/core/component/variable/view/user/UserVariableGridConfiguration.java), [UserVariableClipboardCodec](../../pacos-core/src/main/java/org/pacos/core/component/variable/view/user/UserVariableClipboardCodec.java), [UserVariableDocument](../../pacos-core/src/main/java/org/pacos/core/component/variable/view/user/UserVariableDocument.java).

Legacy `VariableGrid` is deprecated, not scheduled for removal. New consumers should use the common component. Do not add domain-specific columns, database calls or plugin preference services to pacos-common.

### Browser verification checklist

- Small and large lists, footer visibility and focus after adding a row.
- Single/multi-sort, column resizing, hidden columns and reordered layout restoration.
- Buffered validation, inline cell changes and keyboard focus.
- Copy/paste, clipboard permission failures and stale asynchronous results.
- Read-only policies, dirty-state transitions and selection preservation.

The owner reported successful functional use of PanelVariable on 2026-12-05, including compact footer and tab-header focus/clipboard behavior. Full Maven/CI and cross-consumer browser verification remain release gates. See the [final reference implementation](../../../docs/editor-workbench.md#final-panelvariable-reference-implementation-2026-12-05).
