# Shared editor workbench (issue #114)

The new API is additive and lives in pacos-common. Legacy TabSheetUtils, TabMonitoring and GridParam remain unchanged. PanelVariable is the first internal consumer. External plugin migrations have not started.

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

Implement EditorDocument<K> with a stable key, title component, plain-text display name, state, content and removable change listener. Return a document-owned title component (such as a Span or a layout containing an icon and label); update it in place. The displayName() is used for confirmations, tooltips and accessibility. Never share a title component between tabs. Return null content for an externally hosted editor; prepare() must capture its active buffer before selection or persistence. Return completed futures for synchronous domain operations. A save must update the authoritative document state after persistence; errors or canceled dialogs must always settle the stage. Increment state revision on every actual edit, including edits that revert to a clean baseline. Do not derive dirty state from CSS. Use ReadOnlyDocument<K> for viewer/navigation tabs: persistence is disabled by default, while the title and content can still change. supportsSave describes a capability; canSave describes current permission. Optional saveAs and rename workflows must settle their result even when a dialog is cancelled.

openOrSelect reuses the already registered document for a key. The caller should avoid constructing another domain editor for a key that is already open (use find). Standard actions execute inside the sheet; prefixActions and suffixActions accept additional ComponentAction registrations. Invoke closeAll, closeOthers, closeLeft, closeRight or closeUnmodified for batch closing; inspect BatchResult. Close confirmation never intentionally closes a failed save batch. A domain workspace can configure close and order commit hooks. Snapshot includes only keys and selection; consumer owns persistence and resolves keys on restore(snapshot, resolver). Missing keys are skipped. Use a unique tab-instance key when a location may be opened more than once. setContextActions adds document-specific commands. Events include the operation origin; use it to prevent navigation feedback loops. Use the component's selection events, not direct mutation of internal Vaadin children.

For navigation-only workspaces such as Explorer, setEmptyDocumentFactory can reopen a default directory after closing the final tab. The prefix actions remain available when no tabs exist. requestWorkspaceClose bypasses the default factory and should be used for final window shutdown.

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

The stable identity must not change while a row is registered. Configure mutation policies before editing. For buffered editing configure columns and a Binder, then configureBufferedEditor; commitPendingEdit returns false if validation fails. For cell renderers check isRowEditable before changing the model, then call rowEdited exactly once. Programmatic load emits no edit event. Consumers own domain serialization, validation and permission enforcement. Configure GridClipboardCodec<T> to encode selected rows and decode new rows with fresh identities. Paste is asynchronous, rejects stale results after reload/detach, and is limited to 2000 characters. Copy returns whether a request was initiated, not confirmation of browser clipboard success. Global shortcut handlers must not intercept text editing.

## Verification and remaining work

This is an unreleased implementation. Required gates: Maven compilation and test execution; real browser DnD, focus, clipboard and modal checks; asynchronous close and shared-editor verification; minimum platform version and old plugin binary/runtime verification. PanelVariable now uses both shared components; browser and regression verification remain pending. See the issue-114 audit for regression gates.

## Lifecycle extension contract

The coordinator invokes preOpen/postOpen for new registrations and restored documents, workspace preparation before selection and document commands, preSave/save/postSave for persistence, and preClose/close commit/postClose/dispose for interactive closure. Forced disposal does not invoke interactive close hooks. Configure setSelectionCommit for domain selection persistence; configure setCloseContextCommit for atomic close with captured keys, states, decision and fallback selection. A domain close adapter must compare expected state at its own commit boundary; isCurrent() is a UI-side guard, not a database transaction. A committed close with failed reconciliation or cleanup returns COMMITTED_WITH_WARNING and warning messages. Do not retry persistence blindly. A changed revision during preSave rejects the command; capture editor content during prepare, not by mutating the document in preSave. Post-open callbacks currently log failures; open/select returns boolean, not a detailed outcome.

### Variable panel reference

UserVariableGridConfiguration supplies columns and buffered validation, UserVariableClipboardCodec preserves the existing text format, and the domain paste handler merges case-insensitive names. setPasteHandler replaces default append semantics; use registered grid mutation operations within that handler. installAddRowFooter(column) permits a wider column for the add action. VariableGrid remains available but deprecated.

### Focus on document activation

Override `EditorDocument.focusContent()` to request focus on the active grid, code editor or other document-owned control. The default is a no-op. The hook runs after the visual selection and selection event, including fallback selection after closing an active tab. It is not invoked for rejected or unchanged selection, state refresh or save. The consumer must choose a focusable control; shared/external editors may focus their own active content. A failed focus callback is logged and does not roll back selection.
