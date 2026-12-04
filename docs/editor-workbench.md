# Shared editor workbench (issue #114)

The new API is additive and lives in pacos-common. Legacy TabSheetUtils, TabMonitoring and GridParam remain unchanged. No existing plugin has been migrated.

## Tab sheet

Create one PacosEditorTabSheet<K> per workbench. Supply an executor that runs continuations under the owning Vaadin UI lock (including when an asynchronous save completes) and a confirmation function. EditorCloseConfirmation is the managed PacOS modal implementation.

```java
var ui = owner.getUi();
Executor uiExecutor = command -> ui.access(command::run);
var tabs = new PacosEditorTabSheet<UUID>(uiExecutor,
        new EditorCloseConfirmation<>(owner));
tabs.setEmptyContent(new Span("Open a document"));
tabs.addEditorListener(event -> {
    if (event.kind() == EditorTabEvent.Kind.SELECTION_CHANGED) {
        // Synchronize domain navigation using event.key().
    }
});
owner.add(tabs);
```

Implement EditorDocument<K> with a stable key, title, state, content and removable change listener. Return null content for an externally hosted editor; prepare() must capture its active buffer before selection or persistence. Return completed futures for synchronous domain operations. A save must update the authoritative document state after persistence; errors or canceled dialogs must always settle the stage. Increment state revision on every actual edit, including edits that revert to a clean baseline. Do not derive dirty state from CSS. Read-only documents can override save capability as appropriate.

openOrSelect reuses the already registered document for a key. The caller should avoid constructing another domain editor for a key that is already open (use find). Standard actions execute inside the sheet; prefixActions and suffixActions accept additional ComponentAction registrations. Invoke closeAll, closeOthers, closeLeft, closeRight or closeUnmodified for batch closing; inspect BatchResult. Close confirmation never intentionally closes a failed save batch. A domain workspace can configure close and order commit hooks. Snapshot includes only keys and selection; consumer owns persistence and resolves keys on restore. Use the component's selection events, not direct mutation of internal Vaadin children.

## Window integration

Create a single EditorWindowBinding per owner and supply the active sheet. Route the owner's interactive close command to requestClose; do not override DesktopWindow.close to asynchronously veto manager shutdown. On definitive teardown call binding.close and sheet.dispose. Temporary detach/minimize is not disposal. Do not register another handler for the same save shortcut in that window. Existing plugin windows have not been rewired.

## Editable grid

```java
var grid = new PacosEditableGrid<Row, UUID>(Row::id, Row::newEmpty);
grid.addColumn(Row::name).setHeader("Name");
grid.installAddRowFooter();
grid.addMutationListener(event -> documentChanged());
grid.loadRows(initialRows);
```

The stable identity must not change while a row is registered. Configure mutation policies before editing. For buffered editing configure columns and a Binder, then configureBufferedEditor; commitPendingEdit returns false if validation fails. For cell renderers check isRowEditable before changing the model, then call rowEdited exactly once. Programmatic load emits no edit event. Consumers own domain serialization, validation and permission enforcement.

## Verification and remaining work

This is an initial implementation, not a released API. Maven compilation and test execution, browser checks (especially Vaadin header reordering), async disposal, restore, custom per-tab actions, save-as/rename capabilities, shortcut conflicts, clipboard handling, grid selection retention and full event semantics require verification or additional implementation before migration. No compatibility or runtime success is claimed. See the issue-114 audit for regression gates.
