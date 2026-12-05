# Issue 114 — comparative audit and implementation plan

Date: 2026-12-04. Static source audit; no runtime/build verification.

## Baselines
- PacOS: e6a1291df024a075c810f608505a78a3123ac0d7 (Aura-derived feature/unified_editor_workbench).
- ApiNity: 64975fb3980daec367ef2f32a3d3ec373d989b83.
- Database: b8ad86e91ced6a350d46d89467c82fedb1e5b8af.

## Approved boundaries
All component-specific contracts, events, configuration and implementations live in pacos-common, under org.pacos.common.view.tab, .grid and .action (exact internal names remain implementation details). Existing platform SPI belongs in base; CSS in theme; Variables integration in core. No new module or Spring singleton. Prefer composition around Vaadin TabSheet so inherited mutation methods cannot bypass registry/lifecycle invariants. Preserve TabSheetUtils, TabMonitoring and GridParam APIs. No domain DTOs, JDBC or persistence in common.

Plugin parent provides common/base/theme/core with provided scope; BOM already includes common. PluginJar creates parent-first URLClassLoader with host classloader; PluginRuntimeFactory creates child Spring context. Thus no new classloader mechanism is needed. Both plugin POMs currently use parent 3.6.0; Aura parent is 3.7.0-SNAPSHOT but its pacos.version still resolves 3.6.0. Align consumer build BOM deliberately when new common API is available; verify effective POM and shaded JAR do not bundle host types. Verify minimum host version mechanism before publishing migrated plugins; old binaries must still load. Do not retain plugin adapter references in host singletons; release on final window disposal/uninstall.

## Findings and migration matrix

| Source | Extract/reuse | Retain in owner |
|---|---|---|
| ApiNity ReqTabSheet, ReqElementTab | registry, header, open/select, order, empty state | factory, HTTP badge, tree/response links |
| EditorTabLifecycle, EditorTabMenu, EditorTabReordering | command orchestration, menu and reorder | deleted-request recovery and domain operations |
| ElementEditor, SaveChangesEvent, SaveAsNewRequestEvent | state/result adapter pattern | Binder, permissions, optimistic locking, destination dialog |
| EditorWorkspaceUpdates | component-scoped notification hooks | hidden-workspace subscriptions, archive navigation |
| RequestParamGrid | footer, stable row identity, change events, column controls | request-specific renderers, preference policy, OpenAPI fields |
| Variables UserVariableTabSheet, SystemVariableTabSheet | tab management and generic actions | variable selection and domain permission checks |
| UserVariableForm, VariableForm, SaveUserVariableEvent, SaveGlobalVariableEvent | adapter to observable state and persistence outcome | variable validation, scope refresh and persistence |
| VariableGrid, VariableGridEditor, GridParam | buffered row editing and clipboard patterns | variable-specific columns, legacy compatibility |
| Database SqlEditorTabs, SqlDocumentEditorPanel | common headers, actions, selection/order and confirmation | shared editor buffer, async capture and domain workspace |
| SqlDocumentWorkspace, SqlDocumentFileStore, SqlWorkbenchEditorView, SqlEditorWindowController | adapter to batch close/selection hooks | durable drafts, file versions, JDBC sessions, previews and cleanup |

### Risks
- P1: Variables close paths remove dirty tabs without local confirmation; external deletion must be distinguished from explicit discard. User save catches exceptions and returns void; global form mutates original DTO before persistence. UserVariableForm compares summed row hashes and marks changes before external update. Use baseline snapshots/equality, explicit committed outcome and independent dirty state. New global collection can receive ID during save; preserve tab identity.
- P1: ApiNity reads warning theme for dirty state; binder change notification can miss revert; save failure and deleted recovery are separate concerns. SaveAsNewRequestEvent delivers success asynchronously via UI.access; cancellation/failure must also complete adapter result. No indefinite pending future. SaveChangesEvent can invoke recovery on missing request; avoid duplicate recovery paths.
- P1: Database shares a browser editor and captures buffer asynchronously before selecting/saving/closing; a post-selection listener alone cannot preserve data. Use pre-operation preparation and transition revision, no blocking session thread. SqlDocumentWorkspace persists order, close and selection atomically with rollback on checkpoint failure; do not remove generic headers before domain close succeeds. DocumentCommittedException means file persisted but session checkpoint failed: report committed-with-warning, reconcile state and keep tabs open for failed batch. Previews lack save capability and retain execution cleanup. Preserve document-only persisted order and selected preview.
- P1: WindowManagerImpl.close calls DesktopWindow.close then removes registry entries; detachAll and closeAllInstances also use close. Do not implement asynchronous veto by returning early from close() and assuming manager honors it. Use explicit request-close flow before shutdown, preserve force teardown path for logout/uninstall/session invalidation. Minimize can remove element from tree; detach is not final disposal. Use managed child confirmations, cancel on Escape, and ensure close completion is exactly once.
- P1: ShortcutManagerImpl stores listeners in HashSet, invokes first match for active window; duplicate same-window registrations are nondeterministic. Legacy registerShortcutSequences returns shared physical registration; removing it can disable other windows. Use registerShortcutSequence returning logical Registration, one dispatcher per owner/action or explicit focused target arbitration. Do not unregisterAll(window) at component detach. Database currently registers Ctrl/Meta directly on Save button; migrate without duplicate handling.
- P2: ApiNity reorder moves DOM header directly, updates map, reselects tab; isolate Vaadin-specific manipulation and prove order/index/content identity in browser. Database persists order and can reject checkpoint; rollback visible order on failure.
- P2: Variables DTO keys and ApiNity DTO keys must be replaced with immutable stable IDs; include type namespace and transient IDs. Avoid using title or mutable equality. Read-only tabs must remain closable without edit permission.
- P2: GridParam/VariableGrid use sentinel rows and buffered Binder; ApiNity uses footer and live component renderers. Support both editing models; do not return placeholder in domain rows. Row identity must distinguish equal blank DTOs; preference changes are not data changes. Use explicit commit/cancel/validation lifecycle and reversible state; clipboard focus guards preserve text selection.

## Proposed API semantics (signatures illustrative)
PacosEditorTabSheet<K> with immutable key registry, openOrSelect, find, select, updateMetadata/state, replaceKey, reorder, snapshot/restore, save, saveAll, close, closeOthers, closeLeft, closeRight, closeUnmodified, closeAll, requestWorkspaceClose. No-op/missing keys return explicit outcomes, no false events. Registry immutable snapshots; visible ordering is authoritative; selection fallback nearest right then left; empty selection supported. Context menu targets clicked tab without selecting it. Optional capabilities: save/rename/saveAs/close, custom actions and header decorations. Default actions directly invoke component commands, not plugin event bus. Per-tab content and externally hosted shared editor modes.

Document adapter exposes stable key, title, observable state, capabilities, content or selection host, asynchronous prepare and save, and optional batch-close/reorder/selection commit hooks. Use CompletionStage for UI-mediated flows, no join/get under UI lock. Save result distinguishes success, canceled, validation/permission/conflict/persistence failure and committed-with-warning. In-flight operation separately tracked. Dirty, read-only, conflict, deleted/recoverable and busy independent; CSS reflects state only. Revision/identity guards ensure edits during pending operations remain dirty, and stale completion after disposal cannot mutate UI. All UI continuations on owning UI/session lock; explicit cancellation path for modal and teardown.

Close algorithm: capture ordered target IDs and revisions; prepare browser buffer; compute protected targets; prompt once (Save and close / Discard / Cancel). Save sequentially and stop on first failure/cancel; report earlier committed results, close none of requested batch. Before final close revalidate target identity/revision and permissions; domain atomic close/checkpoint hook must succeed before removing headers. External preview/session cleanup remains domain-owned. Close unmodified excludes recoverable drafts. New tabs never join an already-confirmed batch. Distinguish request close from force disposal. Save all skips clean/non-saveable documents and reports outcomes in visible order. For shared editor transitions commit old buffer before final selection and suppress stale callbacks. Emit typed component-local events only after consistent state; include old/new selection/order, origin, outcome, batch completion. Registration removable; separate cancellable preparation from observation.

EditableGrid<T>: explicit row factory, stable row key provider, optional buffered Binder or cell renderer editing, footer Add row action (keyboard and double-click optional), row add/remove/edit events, validation, selection and clipboard policy, configurable columns and optional preference adapter. Keep domain serialization and rules outside common. Distinguish programmatic load from user mutations; handle equal blank rows, cancel, invalid editor, focus and listener disposal. No forced migration of legacy GridParam.

## Delivery sequence
1. PR01: this audit and migration plan; review architecture, no production changes.
2. PR02: ActionRegistry/ActionBar, neutral prefix/suffix, visibility/enabled state, keyboard/accessibility, local events; unit tests.
3. PR03: document state/results, operation coordinator, revisions, batch policies and asynchronous adapter tests (no Vaadin required where possible).
4. PR04: concrete TabSheet, header registry, menus, DnD, selection/preparation, snapshots, empty state; Vaadin tests and browser reorder proof.
5. PR05: managed confirmations, owner window close integration, shortcut ownership/arbitration and disposal; test minimize/reattach/logout and multiple sheets.
6. PR06: EditableGrid and footer, both editing models, clipboard and row identity; focused tests.
7. PR07: Aura theme, docs/example minimal consumer, API Javadocs and light/dark browser review.
8. PR08: ApiNity reference migration, preserve recovery/response/archive behavior and update functionality catalog.
9. PR09: Variables migration, save result and stable keys, permissions/dirty protection; do not broaden to unrelated settings until audited.
10. PR10: Database migration, shared-buffer preparation and domain batch commit adapters; preserve draft/checkpoint/JDBC behavior.
11. PR11: old plugin binary/runtime test, shaded artifact check, plugin install/uninstall/reload, cross-plugin regressions and Sonar. Remove only replaced private duplication.

Feature branch stays separate from Aura. Review audit against Aura-derived branch; never merge workbench into Aura. Aura merges to dev first; rebase/synchronize workbench onto resulting dev, resolve CSS changes and rerun checks. Subsequent implementation PRs should target workbench integration branch until ready for dev.

## Existing regression inventory (method declarations inspected, not execution)
PacOS: ShortcutManagerImplTest 23 (platform alternatives, sequence cleanup/shared keys, legacy first registration); DesktopWindowTest 33 (child ownership, cleanup/minimize); UserVariableTabSheetTest 12; SystemVariableTabSheetTest 7; GridParamTest 17; PluginRuntimeFactoryTest 2. Existing tests assert legacy behavior, retain and add independent new contract tests.
ApiNity: ReqTabSheetTest 28 (revert, save failure, partial batch, recovery, reorder, snapshot, selection); SaveChangesEventTest 11; EditorTabMenuTest 4; RequestParamGridRowsTest 9 (equal blank rows/identity).
Database: SqlDocumentWorkspaceTest 40 (draft restoration, stale revisions, permissions, reorder and discard); SqlDocumentEditorPanelTest 16 (background actions, buffer, confirmation, shortcut); SqlEditorTabsTest 3; SqlWorkbenchEditorViewTest 10 (JDBC lifecycle, detached window close).
Total 215 detected test methods in 14 selected classes; names inventoried, not full assertion-level review or runtime coverage. Other related tests exist (forms, save-as, column preferences, file store, execution controller, plugin lifecycle) and should be run during their migration PR.

## New regression gates
- State: revert to baseline, failed persistence, committed-with-warning, deleted/recoverable, identity collision, async cancellation, dirty during save.
- Batch: left/right/others with inactive anchor, empty scope, partial saves, stale dialog, failed prepare/checkpoint, read-only, no unintended closure.
- Selection: same ID no-op, active/last tab close, background close, shared buffer capture, stale callbacks, no tree feedback loop.
- Reorder: both directions, foreign drop, no-op, browser index/server registry, live component identity, failed persistence rollback.
- Lifecycle: hidden pane still receives workspace updates, reattach no duplicate callbacks, force disposal releases registrations and plugin references, multiple sheets/windows with same shortcuts, CodeMirror/browser conflicts.
- Grid: stable equal rows, footer accessibility, add/remove/edit once, invalid/cancel, clipboard focus, column preference not dirty.
- Integration: actual Vaadin 25 browser behavior, light/dark theme, old plugin binaries, minimum version gating, plugin unload/reload and Maven effective POM.

## Limitations
Static comparative audit of targeted source and test declarations. No Maven build, browser test, live plugin installation or binary compatibility verification performed. Exact Java signatures and implementation details remain proposals; test execution and deeper assertion review are implementation gates, not claimed complete. Project architecture, lifecycle-and-ui, engineering-rules, plugin-runtime and testing skills plus both plugin AGENTS.md reviewed; read remaining task-specific skills before implementation. Use whenCallMethodThenExpectedResult test names without comments, explicit imports, English commits and PR review.

## Explorer extension and final static review — 2026-12-04

Explorer baseline: pacos-dev/plugins @ 907c06bcb9579eca061c3e5310457c70ac7f2fd2. Reviewed ExplorerTabSheet, ExplorerGrid, NavigationPanel, ExplorerSystem, open/refresh events and module POM. Tabs own independent directory history/search; repeated directories are allowed. Use unique tab-instance keys, observable titles, ReadOnlyDocument, prefix new-tab action, optional default root factory, and requestWorkspaceClose for actual shutdown. Keep the 10-tab limit, directory permission checks, navigation, file actions and subscriptions in Explorer. A read-only tab is not a read-only filesystem. Migrate Explorer in its own PR after shared API validation and before final compatibility/regression PR. Verify navigation/title sync, duplicate paths, close-last/close-all root fallback, final shutdown without reopening root, and listener disposal.

Static follow-up changes: event origins, restore, custom actions, Save as/Rename, clipboard codec and selection retention, read-only capability, default workspace factory, distinct workspace shutdown, isolated clipboard request, registry/menu extraction and immediate save identity reconciliation before close commit. Existing plugin sources and existing public platform contracts remain unchanged. Review of source is not proof of compilation; browser DnD, async domain commit atomicity, focus/clipboard behavior, modal/shortcut handling, and binary compatibility remain validation gates. PR 02–07 are logical commits on the integration branch, not individually merged PRs. Do not start consumer migrations until shared implementation is validated.


## Contract convergence — owner-approved direction, 2026-12-05

Preserve consumer functionality, not necessarily consumer implementation. Existing plugin architecture may change to conform to a single deterministic common lifecycle. No plugin-specific concepts or parallel tab registries in common. Use one lifecycle coordinator, optional default hooks, immutable operation contexts, explicit outcomes, and domain adapters. Do not add a hook unless its ordering, ownership and failure semantics are specified.

### Required shared contract extensions before consumer migration

- Workspace preparation once per operation, before capturing the authoritative target revisions. It must support an externally hosted editor even when the action targets another document. Document preparation remains scoped to the target. Revalidate after asynchronous boundaries.
- Open: validate identity and policy, pre-open, insert/select through the coordinator, post-open. Duplicate identity selects the existing instance without allocating another live editor. Failed preparation must not leak resources.
- Select: capture the outgoing editor, pre-select with old/new stable keys, commit domain selection, change visual selection, then post-select and notify. A rejected commit leaves the previous selection unchanged. Closing selected tabs must coordinate the fallback selection with the atomic close commit rather than issuing a competing selection commit.
- Save: workspace preparation, pre-save validation/capture, authoritative revision snapshot, persistence, reconcile committed identity and baseline, post-save, final event/result. Execute the same chain for explicit save, save-all, save-and-close and save-as where applicable. Pre-save rejection prevents persistence. A committed save followed by post-save failure is COMMITTED_WITH_WARNING, never a false persistence failure; retain committed information and prevent closing the failed batch. Adapters must preserve edits newer than the saved revision. No implicit retries or duplicate destination dialogs.
- Close: capability check, workspace preparation, target preparation, snapshot, one confirmation if needed, save chain if requested, revalidation, atomic domain close commit with immutable context including decision, target keys/revisions, origin and proposed remaining selection. Only then remove headers, run post-close cleanup, update selection and publish outcome. Revalidate before commit and require domain compare-and-commit semantics across async persistence; a post-commit cleanup failure cannot be reported as a rollback. Explicit discard differs from closing clean documents and force disposal. Never close a partial failed save batch.
- Dispose: idempotent final resource cleanup independent of interactive confirmation, cancel pending continuations, release registrations. Temporary detach/minimize is not disposal. No waiting on a browser future under UI lock.
- Capabilities: distinguish unsupported action from temporarily prohibited action; canClose policy applies to all user close scopes. Specify batch policy explicitly: blocked target rejects a batch rather than silently pretending it closed; read-only does not imply nonclosable.
- EditableGrid: retain stable row identities, buffered/cell editing, explicit commit/cancel and validation, clipboard focus ownership, configurable footer and column preference adapter; column presentation changes are not document edits. Use shared command contracts rather than plugin-specific keyboard handlers.

### Consumer preservation matrix

| Consumer | Domain adapter responsibilities | Behavior to preserve |
|---|---|---|
| ApiNity | Binder validation, actual persistence, optimistic lock and deleted-request recovery, committed identity/baseline, post-save synchronization | Request/project/folder editors; execution settings versions; response and archive navigation; cross-session tree and variable updates; recoverable drafts; cancellation/failure of destination dialog; partial batch retention |
| Database | Workspace-level browser capture; selection commit; document save and draft checkpoint; atomic close context with discard decision; session/preview cleanup | One shared CodeMirror; persistent document ordering and selection; multiple execution previews; durable untitled drafts after session invalidation; no implicit save of existing SQL files; JDBC session lifetime; committed-file/checkpoint-failure distinction |
| Variables | Validate buffered rows and form snapshot; persist collection/variable; update baseline only after commit; refresh VariableManager and scopes in post-save | Global/user collections, initial/current values, enabled state, JS test action and uniqueness checks, external plugin updates without silently overwriting unsaved edits; stable tab identity when collection receives ID |
| Explorer | Pre-open directory permission/limit; unique instance key; observable title; post-select navigation; independent file actions; default root factory | Duplicate directory tabs, 10-tab limit, search and history per tab, file copy/cut/paste/delete/rename, close-last root fallback, final shutdown without reopening root |

Rechecked SaveChangesEvent, ApiNity EditorTabLifecycle, Database SqlDocumentEditorPanel, ExplorerTabSheet, Variables SaveUserVariableEvent/SaveGlobalVariableEvent and both variable forms against the pinned baselines. This is a contract design update, not an implementation or runtime validation. Outstanding shared implementation gates include selection commit, decision-aware close context, workspace preparation, lifecycle hooks and revision guarantees, close capabilities and grid configuration. Add focused tests for hook ordering, rejection, committed warnings, stale edits, and shared editor fallback before migration. Preserve Maven/browser/binary gates. No consumer source changes in this audit.

## Internal reference migration order — 2026-12-05

Owner approved component-valued title() with separate displayName() for nonvisual use. The final approved order is standalone PanelVariable (including EditableGrid), Settings Global Variables, Explorer, ApiNity and Database. Preserve existing behavior and use the internal consumers to validate the common contract before publishing it. Refactor by cohesive responsibility and independent testability, not arbitrary line counts. PR #117 targets feature/aura_style for CI validation only; do not merge there. Local build of a943871 was reported green by the owner; subsequent commits require verification.

## First consumer migration — PanelVariable (2026-12-05)

Owner changed migration order: standalone PanelVariable first, followed by Settings Global Variables. UserVariableTabSheet now composes PacosEditorTabSheet; UserVariableDocument adapts save and preparation; global key is independent of database ID assignment. UserVariableForm uses PacosEditableGrid with buffered validation and real UUID rows. Legacy VariableGrid is deprecated (not scheduled for removal). Clipboard uses the shared grid and a domain name-merge handler. Interactive window close is guarded; definitive teardown disposes resources. Regression tests added. The reference implementation has since been refined and owner-reported functional verification completed (see final reference baseline below). Full Maven verify, external collection deletion during pending operations, confirmation handling, cleanup audit and cross-consumer regression remain outstanding release gates.

## Final internal reference baseline — 2026-12-05

Baseline: [4f23c06](https://github.com/pacos-dev/pacos/commit/4f23c0659f724e273939ffa8756c2c43d0345b52). PR #117 is still the integration PR; PR02–07 are logical implementation stages, not independently merged PRs.

- [x] Shared action registry/bar, editor registry, stable document identities, lifecycle hooks and guarded batch operations implemented.
- [x] PanelVariable migrated to both common components, including buffered row validation, domain clipboard merge, immutable snapshots, guarded window close and explicit teardown.
- [x] Compact/virtual grid sizing and sticky footer refined; owner reported working behavior.
- [x] Default sorting/resizing, optional multisort/reorder/visibility and consumer-owned column layout persistence.
- [x] Clipboard write confirmation and one batch save notification; synchronization remains per document.
- [x] Header-only focus transfer, including already active header; programmatic navigation preserves focus. Owner reported working shortcuts.
- [x] IDE-like default tab palette, editor-specific dirty/conflict/recovery title colors, light close controls, ellipsis overflow and aligned minimal menu icons.
- [x] Named collection creation dialog and proxy validation (3–255 characters).
- [x] Technical guides and focused regression tests added; owner reported overall functional behavior working.
- [ ] Final branch audit and full Maven/CI/Sonar verification on the final revision; no independent execution claimed.
- [ ] Settings Global Variables migration (permissions, draft/state, external events).
- [ ] Explorer migration (unique tab instances, navigation, root fallback).
- [ ] ApiNity migration (recovery, request/response synchronization, grid preferences).
- [ ] Database migration (shared SQL editor, draft recovery, atomic close/checkpoint, previews).
- [ ] Cross-plugin browser, compatibility and dynamic plugin installation/runtime regression; external deletion/pending operations and shortcut isolation.

The owner-reported functional check is not a substitute for the final automated suite or full browser matrix. Keep legacy APIs available; VariableGrid is deprecated, not removed. Preserve module boundaries and merge Aura into dev before retargeting the workbench PR.

See [implementation guide](editor-workbench.md) and [PacosEditableGrid technical reference](../modules/pacos-common/docs/pacos-editable-grid.md).

## Consumer migration procedure

Use the [editor workbench migration guide](../modules/pacos-common/docs/editor-workbench-migration-guide.md) for each subsequent consumer, including its preservation matrix and regression checklist.

## Settings Global Variables migration — 2026-12-05

Implementation on the workbench branch: `99ffaae`, `c3e00e8`, `eb92b6b`, `810c5e3`. The Settings page now uses `PacosEditorTabSheet<Integer>` and `SystemVariableDocument`; the navigation grid and JavaScript form remain domain components. No new editable-grid dependency or shared API change was introduced.

- Persisted IDs are document keys; opening an existing ID reuses the draft. The form owns independent immutable value snapshots and revision tracking, creates a separate DTO for persistence and updates the original only after a successful save.
- The adapter enforces EDIT_GLOBAL_VARIABLE on save; fields are initialized read-only/disabled without edit permission. Read-only documents can close. The existing Test action and JavaScript editor remain.
- Successful save updates the title and baseline, then notifies the domain grid/variable manager. Shared batch notification replaces per-save success feedback. Refresh of an unopened variable is ignored; refresh of a dirty document preserves its draft. No new database optimistic-lock policy is introduced.
- The existing Settings shortcut dispatcher routes save to the shared sheet. Header selection synchronizes the navigation list; rejected opening restores the active selection. Confirmed domain deletions use removeCommittedDocument, including busy reconciliation.
- PanelSettings supplies the owning window for confirmation and routes its header close through the cached Variables page even when another settings page is visible. Forced close disposes the tab workspace and unsubscribes its grid and sheet listeners; temporary page detach is not disposal.

Verification outstanding: Maven compilation and test execution; real browser CodeMirror edit/revert/save and read-only behavior, confirmation for hidden Settings page, tab selection and external refresh/delete. Existing cross-session concurrency semantics and JavaScript editor client synchronization require browser verification. Explorer follows the shared search component (#115), after the platform workbench is validated and integrated.


## Platform closeout — 2026-12-05

Implementation is complete for the shared components and internal reference consumers. The final focused source review covered Settings close/disposal, owner close warnings, action registration, grid configuration and editor registration/restore. Regression commits: 9fba9ee, 418a10b, 80de481, e786af4. The owner previously reported successful local functional use; this does not establish verification of the final revision.

- [x] Internal Settings Variables migration and aggregate dirty labels in both Variables navigation grids.
- [x] Generic Settings lifecycle contract, Dock reference, shared multi-page confirmation and migration documentation.
- [x] Focused closeout fixes and regression test additions for owner close decisions, committed warnings, registration removal, grid footer/policies/binder and restore/registration cleanup.
- [ ] Full Maven verify and CI on final revision; obtain actual JaCoCo/Sonar report and reach >=80% new-code coverage.
- [ ] Browser verification: shared Settings confirmation and failure paths, native editor synchronization, DnD, focus, clipboard, light/dark.
- [ ] Verify previously compiled plugin installation/runtime compatibility.
- [ ] Aura integration first; confirm integration branch, synchronize workbench and retarget draft PR #117. Do not merge into Aura.
- [ ] Implement independent search component #115 before external consumer migrations (Explorer, ApiNity, Database).
- [ ] Complete external consumer migrations and final cross-plugin regression before closing #114.

No local Maven or coverage execution is claimed for the closeout commits. Do not conflate source-review completion with release approval.
