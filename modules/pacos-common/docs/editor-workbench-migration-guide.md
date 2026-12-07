# Migrating to the PacOS editor workbench

Issue [#114](https://github.com/pacos-dev/pacos/issues/114). Baseline: [1aee2ad](https://github.com/pacos-dev/pacos/commit/1aee2ad411d1ec7b1f9c72a4b467a0e62c56db87). This API is unreleased on the workbench integration branch. Use the [integration guide](../../../docs/editor-workbench.md) for architecture and the [grid technical guide](pacos-editable-grid.md) for detailed examples. Code fragments use consumer-owned types and methods; they are not standalone compilable classes.

## 1. Audit and migration scope

Read AGENTS.md and applicable repository skills. Inventory source files, tests, current behavior, platform dependencies and public APIs before editing. Map document identities, draft/baseline state, persistence, permissions, external updates, all save/close paths, shortcuts, selection, ordering, hidden pane subscriptions and disposal. For grids also inventory row identity, validation, clipboard format and column preferences. Record each behavior, future owner and regression test in the consumer issue. Migrate by cohesive responsibility, not arbitrary line count.

| Existing mechanism | Replacement |
| --- | --- |
| TabSheetUtils, TabMonitoring, local tab maps | PacosEditorTabSheet<K>, EditorDocument<K> |
| CSS-derived dirty flag | DocumentState backed by the draft and persisted baseline |
| Local standard menus and save/close loops | Shared commands and lifecycle |
| Extra toolbar/context actions | ComponentAction, prefixActions(), suffixActions(), setContextActions() |
| Local reorder | Shared ordering, optional setOrderCommit() |
| Owner shortcuts | Existing single dispatcher or EditorWindowBinding |
| GridParam, VariableGrid or custom editable table | PacosEditableGrid<T,K> when row editing is required |
| Persistence, validation, permissions, recovery, preferences | Consumer-owned services and adapters |

The sheet and grid are independent; navigation grids need not migrate. Keep ordinary Vaadin tabs unaffected. Use the existing plugin parent/BOM; align minimum platform version with the new API and do not bundle duplicate shared classes. For the relocated unreleased Search and EditorTabSheet SNAPSHOT contracts, update consumer imports directly; no compatibility adapters are required. Preserve unrelated published legacy APIs. See the [dock workbench migration guide](workbench-migration-guide.md). VariableGrid is deprecated, not removed.

## 2. Establish identity and authoritative state

Use immutable document keys, independent of title or DTO equality. Unsaved documents need a stable transient key; Explorer-like navigation tabs need distinct instance IDs even for identical paths. Separate draft values from the persisted baseline. Compare immutable value snapshots. Increment revision on each actual edit, including a revert to baseline; do not increment merely because persistence assigns a database ID. Notify change listeners when state or title changes.

```java
@Override
public DocumentState state() {
    return new DocumentState(form.revision(), form.isDirty(),
            form.isReadOnly(), form.hasConflict(), form.isRecoverable());
}
```

The form methods are illustrative domain policies. Dirty or recoverable state requires confirmation; conflict/read-only flags remain independent. Successful persistence updates the baseline; failed persistence retains the draft. Do not use CSS classes to determine whether closing is safe.

## 3. Introduce the document adapter

Wrap the existing editor rather than subclassing the shared sheet. See [UserVariableDocument](../../pacos-core/src/main/java/org/pacos/core/component/variable/view/user/UserVariableDocument.java) for a concrete implementation.

| EditorDocument method | Responsibility |
| --- | --- |
| key() | Stable immutable identity |
| title(), displayName() | One document-owned Component and separate plain-text name |
| content() | Existing editor/form; null for an externally hosted shared editor |
| state(), addChangeListener() | Authoritative observable state; removable listener |
| prepare() | Capture browser buffer, commit pending row edit |
| preSave() | Validate and check policy without introducing a new edit revision |
| save() | Persist and return terminal SaveResult<K> |
| postSave(result) | Synchronize dependent views, not repeat persistence |
| preOpen(), postOpen() | Optional preparation and registration |
| preClose(), postClose() | Optional close policy and committed-close callback |
| dispose() | Release owned resources after definitive removal |
| focusContent() | Optional focus on user header activation |

For viewers use ReadOnlyDocument<K>, whose default state is clean/read-only and which does not support saving. Read-only tabs remain closable. For editable documents with insufficient permission retain supportsSave() and override canSave()/state() as appropriate. Also enforce permissions at the service boundary.

```java
@Override
public CompletionStage<Boolean> prepare() {
    return CompletableFuture.completedFuture(form.prepareSave());
}

@Override
public CompletionStage<Boolean> preSave() {
    return CompletableFuture.completedFuture(form.isValid());
}

@Override
public CompletionStage<SaveResult<Key>> save() {
    return CompletableFuture.completedFuture(persistDraft());
}

@Override
public CompletionStage<Void> postSave(SaveResult<Key> result) {
    synchronizeDomainViews();
    return CompletableFuture.completedFuture(null);
}
```

Return SAVED only after persistence. Distinguish cancellation, validation failure, permission denial, conflict and persistence failure. A committed save with subsequent synchronization failure is COMMITTED_WITH_WARNING; never repeat persistence blindly. A replacement key is permitted only for a committed save. Optional Save as and rename must settle their future on all dismissal/error paths, including Escape. Do not block the UI with join()/get(). Capture edits in prepare(), not preSave(), and recheck revision/permissions at the domain commit boundary.

## 4. Replace the old tab container

Construct one sheet per workspace. Capture the owning UI and serialize operations under its session lock. For example:

```java
Executor executor = command -> ui.access(command::run);
var tabs = new PacosEditorTabSheet<Key>(
        executor, new EditorCloseConfirmation<>(owner));
tabs.setEmptyContent(new Span("Open a document"));
```

Configure optional hooks and context actions before registering documents. Replace local tab maps and selected fields with keys(), find(key) and selectedKey(). Check find before constructing a new editor. Opening an existing key must retain the existing instance and draft.

```java
CompletionStage<Boolean> selection = tabs.find(key).isPresent()
        ? tabs.select(key)
        : tabs.openOrSelect(createDocument(key));
selection.whenComplete((accepted, error) -> {
    if (error != null || !Boolean.TRUE.equals(accepted)) {
        synchronizeNavigationFromActiveDocument();
    }
});
```

The callback must run under the owning UI lock and ignore completion after disposal. The example methods are consumer-owned. An open may register a document but reject activation. A rejected first selection leaves the native sheet unselected. Do not mutate Vaadin's internal header index or children directly.

## 5. Migrate events, actions and navigation

Register one workspace listener and own its Registration.

```java
Registration registration = tabs.addEditorListener(event -> {
    switch (event.kind()) {
        case SELECTION_CHANGED -> synchronizeNavigationFromActiveDocument();
        case BATCH_COMPLETED -> {
            if (event.outcome() != null) {
                EditorBatchNotification.show(event.outcome());
            }
        }
        default -> { }
    }
});
```

Use a reentrancy guard around programmatic navigation selection. After rejection restore navigation from selectedKey(), not the requested key. Selecting an unopened navigation item may intentionally remain independent until opened; preserve that behavior. Use event.origin() for routing. OPENED is registration, not necessarily activation; IDENTITY_CHANGED permits metadata reconciliation. REORDERED and SELECTION_CHANGED are notifications, not requests to repeat the operation.

Use setSelectionCommit() and setOrderCommit() for durable state when required. Do not persist the same selection/order twice. Keep per-document postSave synchronization but remove redundant success toasts; use the shared batch presenter. No-op/cancelled saves without committed changes are silent.

```java
tabs.prefixActions().register(new ComponentAction(
        "new-document", "New document", this::createNewDocument));
```

The full action constructor supports a fresh icon supplier, tooltip and enabled/visible policies. Standard commands are already supplied; do not duplicate them. Configure setContextActions() before opening documents.

### Observe aggregate workspace state

Use the shared immutable `EditorWorkspaceState<K>` to mark navigation entries and parent pages. It contains `unsavedKeys()` (documents whose state requires a close decision) and `hasUnsavedChanges()`. The listener immediately receives the initial snapshot, then changed snapshots, including edits, reverts, successful saves, removals and identity changes. Pending committed removals are excluded. It is not a second source of dirty state.

```java
Registration stateRegistration = tabs.addWorkspaceStateListener(
        state -> navigation.setModifiedDocuments(state.unsavedKeys()));
```

The navigation method is consumer-owned: retain an immutable set of document keys, render labels with `pacos-unsaved-label` when their stable key is present, and refresh only items whose membership changed. For trees use the same pattern with their existing renderer. Keep filtering, selection, editing and existing label styles intact. Use the globally defined `--pacos-color-unsaved` palette token; do not use tab-scoped variables outside tabs.

For Settings pages, implement the optional `SettingPageLayout` lifecycle contract. The default page is clean, publishes its initial state and permits close. A dirty page without a close policy rejects close by default.

```java
@Override
public boolean hasUnsavedChanges() {
    return tabs.workspaceState().hasUnsavedChanges();
}

@Override
public Registration addUnsavedChangesListener(Consumer<Boolean> listener) {
    return tabs.addWorkspaceStateListener(
            state -> listener.accept(state.hasUnsavedChanges()));
}

@Override
public CompletionStage<Boolean> requestPageClose() {
    return tabs.requestWorkspaceClose().thenApply(result ->
            result.isCommittedClose() && tabs.keys().isEmpty());
}
```

Override `setWindowOwner(DesktopWindow)` if managed child dialogs need an owner and `dispose()` to release resources on definitive removal. A page without a TabSheet may implement these methods with its own Binder/draft state and asynchronous save/discard confirmation. Publish state changes to listeners and return false on cancellation or failure. Return true only after successful resolution of pending operations and drafts; do not mark dirty data as clean merely to permit closing.

PanelSettings inspects every instantiated page, including hidden cached pages. When more than one page is dirty and all dirty pages support a shared decision, it presents one general confirmation. Otherwise it retains page-specific confirmation for compatibility. It resolves pages sequentially, stops at rejection, and rechecks that no current page is dirty before shutdown. Previously committed saves/closes are not rolled back if another page rejects close. No new pages may be silently included after the close snapshot. Forced removal calls dispose, not an interactive confirmation. The parent navigation marks dirty pages independently of visibility. Remove registrations on definitive disposal, not on temporary detach.

For a page that supports a shared Settings decision, also override `supportsSharedCloseDecision()`, `canSaveChanges()` and `requestPageClose(SettingsCloseDecision)`. The overloaded close method must apply the owner's decision without opening another confirmation. For a sheet-backed page, map SAVE/DISCARD to the common `CloseDecision` and call `tabs.requestWorkspaceClose(choice)`. Return false on CANCEL or an unresolved/failed close; return true only for a committed close with no remaining documents. Keep the no-argument close method for standalone/page-specific confirmation. See SystemVariableSettings for the complete adapter and DockSettings for a simple form.

Reference implementations: `UserVariableTabSheet` / `UserVariableCollectionGrid` / `UserCollectionValueProvider` (including Global collection's stable key before and after persistence), and `SystemVariableSettings` / `SystemVariableGrid` / `PanelSettings`. Do not change the persisted display name or derive dirty state from rendered CSS.

## 6. Migrate close and external deletion

Use close(key), closeAll(), closeOthers(), closeLeft(), closeRight() or closeUnmodified(). Required save failure/cancellation prevents closing the batch; earlier committed saves remain committed. Do not treat every terminal completion as success. For atomic domain close use setCloseContextCommit() and inspect captured targets, expected states, decision, previousSelection and nextSelection. isCurrent() is a UI-side check, not a database transaction. A simple consumer can leave the default hook unchanged.

```java
tabs.removeCommittedDocument(deletedKey);
```

Call this only after external deletion is confirmed and committed in the domain. True means accepted, not necessarily removed immediately. Busy operations queue removal; repeated requests are deduplicated. Do not use it to silently discard recoverable documents.

Pending committed removals are excluded from fallback selection. A deletion arriving during asynchronous close commit can invalidate the selection previously passed to the domain. The sheet reports COMMITTED_WITH_WARNING when the actual fallback differs. Reconcile persisted selection with selectedKey() on batch completion; do not repeat closeCommit. A later external deletion is a separate domain update.

For final window shutdown use requestWorkspaceClose(), which does not reopen a default document. Check outcome and empty workspace before shutdown. A committed warning requires explicit reconciliation. EditorWindowBinding shuts down on a committed close (COMPLETED or COMMITTED_WITH_WARNING) and an empty sheet. Use BatchResult.isCommittedClose() for close outcomes only; save warnings do not authorize shutdown. Forced teardown calls dispose() without interactive confirmation. Temporary detach/minimize is not disposal.

When replacing an owner header close button, use WindowHeader.addCloseButton(replacement); the header owns replacement and standard Close/Minimize/Maximize ordering. No manual removal is needed. Release only registrations owned by the consumer.

## 7. Route shortcuts and focus

Use one owner-level dispatcher per shortcut. Either retain the existing dispatcher (PanelVariable) or use EditorWindowBinding(owner, shortcuts, activeSheetSupplier). Do not register both. Route save to tabs.save(tabs.selectedKey(), EditorTabEvent.Origin.SHORTCUT).

For grid copy/paste/delete use non-explicit mode for window shortcuts and explicit mode for menu commands. Preserve native text editing and browser/CodeMirror selection. The grid rejects clipboard shortcuts while a buffered editor is open or when focus is outside the grid.

```java
@Override
public void focusContent() {
    grid.focusRows();
}
```

Focus transfers on user header activation, including clicking an active header. Programmatic navigation, restore, save and close fallback do not steal focus. Do not add a competing focus listener.

## 8. Migrate editable grids when required

1. Introduce stable row identity independent of mutable business values; provide a new row factory.
2. Instantiate PacosEditableGrid<T,K>, configure columns and load actual rows, not sentinel rows.
3. Install shared footer and choose compact row limit; use a bounded parent with pacos-editable-grid-container.
4. Configure buffered Binder editing or component-renderer editing. Buffered mode uses configureBufferedEditor(binder) and commitPendingEdit() in prepare. Renderer mode checks isRowEditable(row) and calls rowEdited(row) after an accepted mutation.
5. Connect addMutationListener() to draft snapshots/revisions. loadRows() is not a user edit. Persist rows(), not a filtered/sorted visual view.
6. Apply setMutationPolicies(add, edit, remove) and refreshPolicies() when permission changes.
7. Implement GridClipboardCodec<T>; preserve the existing format and give decoded rows fresh identities. Use setPasteHandler() for domain merge when required.
8. Keep sorting/resizing defaults. Enable multisort, reorder and column visibility only where needed. Persist getColumnLayout() through the domain preference service; applyColumnLayout() restores it. Observe user changes through addColumnLayoutChangeListener(). Column layout does not dirty the document.

```java
var grid = new PacosEditableGrid<Row, UUID>(Row::id, Row::newEmpty);
grid.addColumn(Row::name).setKey("name").setHeader("Name");
grid.installAddRowFooter();
grid.addMutationListener(event -> updateDraftState());
grid.loadRows(initialRows);
```

Clipboard completion is asynchronous; copySelectedRows returns request acceptance, not write success. Shared notifications report confirmed copy and successful paste. Respect stale-result guards and handle exceptional paste completion under the owning UI lock. See the [grid guide](pacos-editable-grid.md) for full examples, policy and layout configuration.

## 9. Consumer-specific preservation matrix

| Consumer | Required migration behavior |
| --- | --- |
| PanelVariable (reference) | Both components; UUID rows; collection/global key; clipboard name merge; navigation focus; guarded close; external deletion; named collection dialog; aggregate dirty labels in collection navigation |
| Settings Global Variables (implemented; verification pending) | Sheet only; existing JavaScript form and Test action; stable system variable identity; independent draft/baseline; EDIT_GLOBAL_VARIABLE; external rename/refresh/deletion; close without edit permission; aggregate dirty labels in variable grid and Settings tree |
| Explorer | Read-only navigation documents, distinct tab instance IDs, directory history/search, file operations, maximum tab count, root fallback after last interactive close, no fallback on workspace shutdown |
| ApiNity | Request/response synchronization, HTTP badge, archive and deleted-request recovery, save-as replacement identity, buffered/inline field behavior, clipboard formats and persisted grid preferences |
| Database | Externally hosted editor, per-document capture before selection, execution previews, persisted order, draft recovery across session failure, no silent save of existing SQL files, atomic close/checkpoint and committed warnings |

Inspect the current consumer before implementation; this table is a preservation target, not proof those migrations have been implemented.

## 10. Remove duplication and validate

Remove obsolete local maps, dirty CSS logic, menu builders, redundant save/close loops, duplicate listeners and shortcuts only after checking references. Retain public legacy APIs and unrelated domain behavior. Use common CSS and PacosSvgIcon rather than adding consumer-specific menu icon gutters. Do not force migration of unrelated controls.

### Regression checklist

- [ ] Same key reuses editor and draft; first rejected selection leaves native selection null.
- [ ] Rejected navigation selection restores active collection; no recursive events.
- [ ] Actual edit, revert, failed save, permission denial and revision changes are covered.
- [ ] Aggregate dirty state marks matching navigation entries and parent pages; clean/failed/partial saves, revert, discard, external removal, stable identity and listener disposal are covered. Verify light/dark colors outside tab scope.
- [ ] Save selected/all, partial save and committed warnings; one terminal notification.
- [ ] Close one/others/left/right/all/unmodified, Save/Discard/Cancel, active/inactive/last tab.
- [ ] External deletion while idle, selecting, saving, confirming and committing close; deduplication; fallback excludes deleted keys; async fallback mismatch produces a warning.
- [ ] Reorder, snapshot/restore, identity replacement collision and shared editor capture.
- [ ] Read-only close, domain recovery, cancellation and all async dialog terminal paths.
- [ ] Owner close vs forced dispose, hidden pane updates, listener cleanup and shortcut isolation.
- [ ] Tab click (including current tab) focuses content; external navigation does not; text editors retain native shortcuts.
- [ ] If grid migrated: stable equal rows, buffered/inline validation, add/remove/edit, footer and viewport, clipboard failure/stale response, column preference restoration.
- [ ] Browser light/dark visuals, DnD, focus, clipboard and modal behavior.
- [ ] Maven tests, CI/Sonar with at least 80% new-code coverage, plugin packaging and dynamic installation/runtime/binary compatibility.
- [ ] Multiple dirty Settings pages: shared save/discard/cancel, failure, permission change, legacy fallback and hidden pages.
- [ ] Restore resolver failure, mismatched identity and disposal during pending open; no leaked registrations.

Use focused JUnit tests with when...Then... method names and no explanatory comments in new tests. Record which tests were actually executed and the validated commit; distinguish static review, owner-reported manual checks and automated results.

## 11. Delivery and reference sources

Current reference: [PanelVariable](../../pacos-core/src/main/java/org/pacos/core/component/variable/view/PanelVariable.java), [UserVariableTabSheet](../../pacos-core/src/main/java/org/pacos/core/component/variable/view/user/UserVariableTabSheet.java), [UserVariableDocument](../../pacos-core/src/main/java/org/pacos/core/component/variable/view/user/UserVariableDocument.java), [UserVariableForm](../../pacos-core/src/main/java/org/pacos/core/component/variable/view/user/UserVariableForm.java).

Shared sources: [PacosEditorTabSheet](../src/main/java/org/pacos/common/view/tab/PacosEditorTabSheet.java), [EditorDocument](../src/main/java/org/pacos/base/component/tab/document/EditorDocument.java), [PacosEditableGrid](../src/main/java/org/pacos/common/view/grid/PacosEditableGrid.java). Tests: [PacosEditorTabSheetTest](../src/test/java/org/pacos/common/view/tab/PacosEditorTabSheetTest.java), [PacosEditableGridTest](../src/test/java/org/pacos/common/view/grid/PacosEditableGridTest.java).

Delivery sequence: validate the platform workbench and its internal reference consumers, integrate the platform after Aura, implement the independent search component (#115), then migrate Explorer → ApiNity → Database. Keep #114 open through the external consumer migrations and final regression. Keep changes reviewable and update the consumer issue and documentation after each migration. Workbench PR #117 must not merge into Aura; merge Aura into dev first, synchronize and retarget the workbench branch, then verify the release gates. See the [implementation plan](../../../docs/issue-114-implementation-plan.md).

### Settings without an editor workbench

`DockSettings` is a reference for a simple form: compare current selected activator keys with the persisted snapshot, publish Boolean transitions via `addUnsavedChangesListener`, update the baseline only after registry persistence succeeds, and restore the actual controls on discard. `requestPageClose()` returns true for clean state or a completed save/discard decision, false for dismissal. Failed save retains the draft and keeps the confirmation open. No TabSheet dependency is required. The explicit shared decision invokes the same save/discard methods without displaying another dialog.
