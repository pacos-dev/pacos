# Shared editor workbench (issue #114)

The editor document, state, result and event contracts live in pacos-base (`org.pacos.base.component.tab` and `org.pacos.base.component.tab.document`). Concrete editor components live in pacos-common. Legacy TabSheetUtils, TabMonitoring and GridParam remain unchanged. PanelVariable is the first internal consumer. External plugin migrations have not started.

For full dock layout, fixed rail actions and layout persistence, see [PacosWorkbench](workbench.md). It is independent of the editor document lifecycle.

For migration of an existing editor, follow the [step-by-step migration guide](../modules/pacos-common/docs/editor-workbench-migration-guide.md).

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

### Open-tab retention (#144)

Settings → System → Resource Management provides a system-wide limit (default
25, allowed range 1–100) for each independent PacosEditorTabSheet. Only the
administrator or root role can change it. The limit is read on a new document
open, not on selection of an existing document, changing the setting, or
restoration. A restored workspace can temporarily exceed the limit.

On new admission the sheet makes room for the incoming document using least
recently used order, independent of header reordering. The platform prepares the
workspace once and validates each candidate through the existing prepare,
canClose and preClose hooks. Dirty, recoverable, conflicting and vetoed
documents are excluded; clean read-only documents are eligible. The accepted
candidates are closed in a single guarded domain close commit. No save or discard
confirmation is issued. If not enough candidates can close, the available clean
tabs are still closed and the new open is rejected. For example, 100 clean
restored tabs at limit 25 require closing 76 to admit one more; 30 dirty tabs
are retained and block new opens.

TabSheetState persists the independent oldest-to-newest accessOrder by tab ID.
Older stored envelopes without that property use visual order as the initial
fallback, with the selected tab most recent. Restoration still creates all
available documents within the existing persisted-state safety limit. Domain
draft persistence is not changed.

For consumers with domain-side creation or persistence, use
`openNew(Supplier<? extends EditorDocument<K>>)`. The supplier is invoked
only after successful retention, on the owning UI executor with admission
reserved. It must create a new identity; select existing documents with
`select`. A busy/disposed workspace or retention refusal never invokes the
supplier. Factory exceptions complete the stage exceptionally. If a factory
commits domain data but UI registration subsequently fails, the consumer
must reconcile the domain state. The original eager `openOrSelect` method
remains available for side-effect-free adapters.

Consumers may register `setRetentionProtection` for domain resources that
must not be evicted automatically (such as active JDBC sessions). This is
independent of manual close rules. Per-session aggregate limits remain out
of scope.

## Window integration

Create a single EditorWindowBinding per owner and supply the active sheet. Route the owner's interactive close command to requestClose; do not override DesktopWindow.close to asynchronously veto manager shutdown. On definitive teardown call binding.close and sheet.dispose. Temporary detach/minimize is not disposal. Do not register another handler for the same save shortcut in that window. PanelVariable routes interactive close to requestWorkspaceClose and definitive teardown to dispose; its existing owner shortcuts dispatch to the active editor. External plugin windows have not been rewired.

## Editable grid

```java
var grid = new PacosEditableGrid<Row, UUID>(Row::id, Row::newEmpty);
grid.addColumn(Row::name).setHeader("Name");
grid.installAddRowFooter();
grid.addMutationListener(event -> documentChanged());
grid.loadRows(initialRows);
```

The stable identity must not change while a row is registered. Configure mutation policies before editing. For buffered editing configure columns and a Binder, then configureBufferedEditor; commitPendingEdit returns false if validation fails. For cell renderers check isRowEditable before changing the model, then call rowEdited exactly once. Programmatic load emits no edit event. Consumers own domain serialization, validation and permission enforcement. Configure GridClipboardCodec<T> to encode selected rows and decode new rows with fresh identities. Paste is asynchronous, rejects stale results after reload/detach, and is limited to 2000 characters. Copy returns whether a request was initiated, not confirmation of browser clipboard success; the grid shows a success/error notification after the browser response or timeout. Successful paste also shows a notification. Global shortcut handlers must not intercept text editing.

## Verification and remaining work

This is an unreleased implementation. Required gates: Maven compilation and test execution; real browser DnD, focus, clipboard and modal checks; asynchronous close and shared-editor verification; minimum platform version and old plugin binary/runtime verification. PanelVariable now uses both shared components. The owner reported successful local functional use on 2026-12-05, including footer, clipboard/focus and menu refinements. Full Maven, cross-consumer/browser regression and runtime/binary verification remain release gates. See the issue-114 audit for regression gates.

## Lifecycle extension contract

The coordinator invokes preOpen/postOpen for new registrations and restored documents, workspace preparation before selection and document commands, preSave/save/postSave for persistence, and preClose/close commit/postClose/dispose for interactive closure. Forced disposal does not invoke interactive close hooks. Configure setSelectionCommit for domain selection persistence; configure setCloseContextCommit for atomic close with captured keys, states, decision and fallback selection. A domain close adapter must compare expected state at its own commit boundary; isCurrent() is a UI-side guard, not a database transaction. A committed close with failed reconciliation or cleanup returns COMMITTED_WITH_WARNING and warning messages. Do not retry persistence blindly. If an external committed deletion invalidates the fallback selection while the asynchronous close hook is running, the sheet selects a surviving document (or null) and returns COMMITTED_WITH_WARNING when that selection differs from CloseContext.nextSelection(). The consumer must reconcile its persisted selection with selectedKey() upon batch completion; the close hook is not invoked again. A changed revision during preSave rejects the command; capture editor content during prepare, not by mutating the document in preSave. Post-open callbacks currently log failures; open/select returns boolean, not a detailed outcome.

### Variable panel reference

UserVariableGridConfiguration supplies columns and buffered validation, UserVariableClipboardCodec preserves the existing text format, and the domain paste handler merges case-insensitive names. setPasteHandler replaces default append semantics; use registered grid mutation operations within that handler. installAddRowFooter(column) permits a wider column for the add action. VariableGrid remains available but deprecated.

### Focus on document activation

Override `EditorDocument.focusContent()` to request focus on the active grid, code editor or other document-owned control. The default is a no-op. The hook runs after a successful client header selection or a click on the already selected header. Programmatic open/select, restore, close fallback, save and state refresh do not request focus, preserving keyboard shortcuts in external navigation controls. A failed focus callback is logged and does not roll back selection.

## Final PanelVariable reference implementation (2026-12-05)

Source baseline: [4f23c06](https://github.com/pacos-dev/pacos/commit/4f23c0659f724e273939ffa8756c2c43d0345b52).

```text
PanelVariable
  UserVariableCollectionGrid (navigation; legacy Grid)
  UserVariableTabSheet (composition and domain events)
    PacosEditorTabSheet<UserVariableDocumentKey>
      UserVariableDocument (document adapter)
        UserVariableForm
          PacosEditableGrid<UserVariableDTO, UUID>
```

| Responsibility | Implementation |
| --- | --- |
| Stable document key | UserVariableDocumentKey; global collection identity survives first persistence |
| Dirty/revision state | UserVariableForm baseline/current row snapshots; UUID identity independent of mutable name |
| Domain grid configuration | UserVariableGridConfiguration, buffered Binder validation |
| Clipboard format and merge | UserVariableClipboardCodec; case-insensitive name merge in UserVariableForm |
| Domain persistence and synchronization | SaveUserVariableEvent.persist / synchronize via UserVariableDocument |
| Selection and shortcut routing | UserVariableTabSheet; owner window shortcuts, explicit menu commands, focused-grid guards |
| Collection creation | NewCollectionDialog; 3–255 characters after strip, named creation validated in proxy |
| Window lifecycle | PanelVariable interactive close and definitive dispose |

### Batch notifications

Keep persistence and post-save synchronization in the adapter. Do not display a success toast for each postSave call. Subscribe once to the terminal event:

```java
tabs.addEditorListener(event -> {
    if (event.kind() == EditorTabEvent.Kind.BATCH_COMPLETED
            && event.outcome() != null) {
        EditorBatchNotification.show(event.outcome());
    }
});
```

The optional shared presenter counts committed saves, excludes skipped documents, aggregates distinct problems and emits one notification. A partial batch reports committed count and problems, rather than claiming that all targets saved. No-op save and cancellation without committed changes are silent. Warnings use the neutral info notification. Legacy SaveUserVariableEvent.fireEvent retains its individual success notification; the migrated adapter does not use it.

### Focus and shortcut integration

```java
@Override
public void focusContent() {
    form.getVariableGrid().focusRows();
}
```

Clicking a tab header transfers focus to its grid, even when it is already selected. Opening/selecting from the collection grid preserves navigation focus. The shared grid tracks focusin/focusout using a dedicated marker, excludes text input targets and rejects shortcuts while a buffered editor is open. Explicit toolbar copy/paste commands bypass the grid focus requirement, not editing/permission guards. Copy confirmation is asynchronous. Do not register duplicate owner shortcuts.

### Presentation

The global Vaadin tabs stylesheet now uses the IDE-like palette in both color schemes: transparent inactive tabs, secondary inactive text, subtle selected background/border and standard selected text; neutral variant remains available. Editor-specific CSS displays dirty titles in blue, recovery in orange and conflicts in red. Close icon appears on active/hover/focus-within tabs without shifting the header layout. Overflow is a vertical ellipsis. Tab context menu icons are limited to Save, Close and left/right close; overflow has an icon for Save only. Both use the existing desktop menuitem alignment (no second icon gutter).

Grid data columns default to sorting/resizing; multisort, reorder and visibility configuration are opt-in. The native footer follows short grids and remains accessible in bounded scrolling layouts. Use the [grid technical guide](../modules/pacos-common/docs/pacos-editable-grid.md) for examples and configuration.

### Remaining migration order

Platform quality gates → Aura integration and workbench merge → shared search component (#115) → Explorer → ApiNity → Database. Keep issue #114 open until consumer-specific preservation and cross-plugin regression gates are met. Do not merge the workbench into Aura; synchronize onto dev after Aura merges.

## Settings Global Variables migration — 2026-12-05

Implementation on the workbench branch: `99ffaae`, `c3e00e8`, `eb92b6b`, `810c5e3`. The Settings page now uses `PacosEditorTabSheet<Integer>` and `SystemVariableDocument`; the navigation grid and JavaScript form remain domain components. No new editable-grid dependency or shared API change was introduced.

- Persisted IDs are document keys; opening an existing ID reuses the draft. The form owns independent immutable value snapshots and revision tracking, creates a separate DTO for persistence and updates the original only after a successful save.
- The adapter enforces EDIT_GLOBAL_VARIABLE on save; fields are initialized read-only/disabled without edit permission. Read-only documents can close. The existing Test action and JavaScript editor remain.
- Successful save updates the title and baseline, then notifies the domain grid/variable manager. Shared batch notification replaces per-save success feedback. Refresh of an unopened variable is ignored; refresh of a dirty document preserves its draft. No new database optimistic-lock policy is introduced.
- The existing Settings shortcut dispatcher routes save to the shared sheet. Header selection synchronizes the navigation list; rejected opening restores the active selection. Confirmed domain deletions use removeCommittedDocument, including busy reconciliation.
- PanelSettings supplies the owning window for confirmation and routes its header close through the cached Variables page even when another settings page is visible. Forced close disposes the tab workspace and unsubscribes its grid and sheet listeners; temporary page detach is not disposal.

Verification outstanding: Maven compilation and test execution; real browser CodeMirror edit/revert/save and read-only behavior, confirmation for hidden Settings page, tab selection and external refresh/delete. Existing cross-session concurrency semantics and JavaScript editor client synchronization require browser verification. Explorer follows the independent shared search component (#115) after platform validation.


## Final platform integration notes — 2026-12-05

The Settings Variables and Dock reference pages now use the public SettingPageLayout contract for observable unsaved changes, page close decisions, window ownership and definitive disposal. Multiple dirty pages that support a shared decision use one owner confirmation; single pages and legacy implementations retain page-specific confirmation. Shared save/discard runs sequentially and stops at rejection. Prior successful saves are not rolled back. See the [migration guide](../modules/pacos-common/docs/editor-workbench-migration-guide.md) for the full contract.

For final workspace shutdown, use BatchResult.isCommittedClose() and verify keys().isEmpty(); a committed warning alone does not block shutdown. This policy applies to PanelVariable, SystemVariableSettings and EditorWindowBinding. Restore resolves documents lazily; a throwing resolver returns false, retains previously restored documents and attempts to select the available fallback. A mismatched resolved identity is released and skipped. Failed registration releases the state subscription, menu and document. Consumers must avoid constructing duplicates before openOrSelect.

Quality gates remain open: full Maven verify, at least 80% new-code coverage in Sonar, browser regression, dynamic plugin compatibility and final PR retarget after Aura integration. Source review and added tests are not measured coverage.
