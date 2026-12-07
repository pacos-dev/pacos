# Migrating plugin workbenches to PacosWorkbench

Issue [#129](https://github.com/pacos-dev/pacos/issues/129). Use the [public API guide](../../../docs/workbench.md), [editor migration guide](editor-workbench-migration-guide.md), [view preference guide](workbench-view-preferences.md) and repository skills. Workbench and relocated Search/EditorTabSheet APIs are unreleased SNAPSHOT contracts. No legacy layout migration, source/binary bridge or duplicate compatibility classes are required for these contracts. Unrelated published APIs are unchanged.

## 1. Inventory before changing code

Inventory all views, stable identifiers, permitted docking positions, initial active views, existing splitter percentages, fixed rail actions, editor/document ownership, context changes, event subscriptions, close paths, and preference storage. Identify domain resources and state that must remain with the plugin (connections, files, requests, drafts, execution state). Record behavior and regression tests in the consumer issue. Migrate one plugin at a time: Database, Automation, ApiNity, then Mock Server.

## 2. Align the platform dependencies

Use the aligned PacOS 3.7.0-SNAPSHOT parent/BOM after the platform build and quality gates pass. Keep PacOS dependencies provided by the host; do not shade duplicated shared API or implementation classes. Verify the runtime plugin name matches WorkbenchKey.pluginId().

Update imports directly, with no aliases:

| Previous public contract | New package / type |
| --- | --- |
| org.pacos.common.view.search.SearchVisibility / SearchGridOptions | org.pacos.base.component.search (same names) |
| SearchController.State | org.pacos.base.component.search.SearchState |
| org.pacos.common.view.tab.document.* (EditorDocument, ReadOnlyDocument, DocumentState, SaveResult, BatchResult, CloseDecision, CloseContext, CloseCommitResult) | org.pacos.base.component.tab.document (explicit imports) |
| org.pacos.common.view.tab.EditorTabEvent / EditorTabSnapshot / EditorWorkspaceState | org.pacos.base.component.tab (same names) |

Existing SearchProvider, SearchTarget, SearchEntry, SearchField, SearchMatch, FieldMatch, SearchScope, SearchMode and SearchNavigationMode already belong to base. Concrete PacosSearchBar, SearchBinding, adapters, PacosEditorTabSheet, EditorLifecycle and EditorWindowBinding remain in common. Search for old imports, nested state references, reflective names, tests and docs; compile all actual consumers against the aligned snapshot.

## 3. Replace layout definitions and local docking

| Legacy responsibility                              | Shared replacement                                                                   |
|----------------------------------------------------|--------------------------------------------------------------------------------------|
| Local workbench/view enums                         | WorkbenchDefinition and WorkbenchViewDefinition; retain domain IDs as stable strings |
| Local LayoutManager / content split trees          | PacosWorkbench and WorkbenchTopology                                                 |
| Local rail menu, button order, drag listeners      | WorkbenchView registration and shared per-view context menus                         |
| Custom fixed toolbar or rail controls              | addRailAction(position, component)                                                   |
| Local layout config DTO, serialization, repository | WorkbenchStateStore, injected from the plugin context                                |
| Local document/session manager                     | Retain plugin responsibilities; use PacosEditorTabSheet when appropriate             |
| Context-dependent view caching                     | WorkbenchView.contextual, with plugin-owned document caching if needed               |
| Optional UI preferences inside a view              | WorkbenchViewState<S> when there is a concrete need                                  |

Do not delete domain entities, draft stores, permissions or services just because a class name contains Workbench. Delete replaced local UI infrastructure only after its consumers and tests migrate. Do not migrate old SNAPSHOT layout preferences; first open uses the new definition.

### Default layouts to preserve

- Database: STANDARD; explorer and open sessions on the left, SQL editor and results on the right, additional SQL files and logs available; main split 30%, vertical splits 70%. Retain modal connection/driver configuration, draft and connection lifecycle.
- Automation: EXTENDED; existing six dock regions and fixed BPMN editor. Preserve Project and Blocks initially visible, existing ten view IDs/allowed positions and splitter defaults. Use explicit plugin context for editor/execution selection, keep domain restoration and block configuration separate.
- ApiNity: STANDARD; Explorer and Request initially visible, response, history and project variables retained as available views; main split 30%, vertical splits 50%. Keep OpenApiRailMenu as fixed rail content. Retain request state, history, credentials, response artifacts and draft/conflict handling.
- Mock Server: STANDARD; explorer/runtime state at left top, Responses and Project Variables at left bottom, shared editor sheet at right top, no required default right-bottom view. Keep WireMock lifecycle and automation arbitration outside the UI.

These are migration reference requirements, not claims that consumers have already been migrated. Check actual current source before finalizing each definition.

## 4. Register factories and create the owner-bound workbench

In a prototype DesktopWindow, inject WorkbenchStateStore. Use the actual runtime plugin ID. For STANDARD pass null center; for EXTENDED supply the existing, unparented center component. Each factory must return a non-null component belonging to that view identity. Never reparent the same component into two docked views or into a fixed action.

Example EXTENDED fragment, inside the existing Automation-like window. Here EditorContext, projectViewFactory, detailsViewFactory, editorTabs and settingsAction represent consumer-owned objects/methods, not additional platform APIs.

```java
var topology = WorkbenchTopology.EXTENDED;
var definition = new WorkbenchDefinition(
        new WorkbenchKey(pluginId, "main", workspaceId),
        topology,
        List.of(
                new WorkbenchViewDefinition("project", WorkbenchPosition.LEFT_TOP,
                        topology.positions(), true),
                new WorkbenchViewDefinition("details", WorkbenchPosition.RIGHT_CENTER,
                        topology.positions(), true)),
        Map.of(WorkbenchSplitter.LEFT_DOCK, 25.0));

List<WorkbenchView<EditorContext>> views = List.of(
        WorkbenchView.workspace("project", "Project",
                PacosSvgIcon.SEARCH::create, projectViewFactory),
        WorkbenchView.contextual("details", "Details",
                PacosSvgIcon.FILE_TEXT::create, detailsViewFactory));

var workbench = PacosWorkbench.persisted(this, definition, views,
        workbenchStateStore, editorTabs, initialContext);
workbench.addRailAction(WorkbenchPosition.LEFT_TOP, settingsAction);
add(workbench);
```

Connect existing selection changes to workbench.setContext(context), with null for no selection. Use the existing editor events and stable document identities; a new context equal to the old one does not rebind. Keep a distinct context identity if the selected document changes. Supply a valid empty-state component for null contexts. Do not call workbench operations from a factory or capture/restore callback.

Fixed actions accept arbitrary Vaadin components (including existing menus), remain in registration order, and do not enter the persisted layout. Use the returned Registration to remove an action.

## 5. Separate layout and domain persistence

Remove replaced local layout save/load calls, configuration DTOs, repository methods and close-time layout writes. Let PacosWorkbench own layout snapshots and revisions. Never import core persistence entities or call core implementations from a plugin. Do not remove plugin database migrations that have already shipped; handle obsolete schema separately if needed.

Use WorkbenchViewState<S> only for small presentation preferences, not domain objects, unsaved SQL, request payloads, connection state or document restoration. Capture and restore a typed immutable DTO. If a preference requires rows or a browser, defer its application until ready. Supply defaultState() only when the plugin defines valid defaults. Use stateVersion() for incompatible schemas and stateScope() for a stable, bounded context namespace when appropriate. Explicit saveViewState(id) is optional. resetViewState(id) does not reset docking or other views.

## 6. Preserve window lifecycle and domain cleanup

Bind the workbench to the owning DesktopWindow using the persisted(owner, ...) factory. Keep close confirmations and domain checks in the plugin; hiding/moving a view never closes a document. Definitive window cleanup checkpoints view preferences before releasing component references. Keep resources needed by captureState alive until that checkpoint. If a custom close path bypasses managed close, call dispose() explicitly before destroying resources. Repeated disposal is safe. Minimize and temporary detach must not dispose the workbench.

A close request made by a view factory or preference callback is supported. Workbench teardown completes synchronously as the active transition unwinds, without running a new preference capture against possibly closed plugin resources. Do not rely on preference capture after such a close; checkpoint before destroying domain resources if needed.

Review all external listener registrations, subscriptions, timers and asynchronous callbacks. Use existing component-scoped subscription helpers and UI.access under the correct session. Reject obsolete callbacks after close/unload. Do not retain live plugin components or DTO classes in global/static maps. The platform's window cleanup does not replace plugin-owned domain cleanup or authorization checks.

## 7. Styles and integration

Use native Vaadin components, PacosSvgIcon, PacOS shared Aura styling and theme variables. Remove replaced plugin-local dock, rail and splitter CSS; preserve domain-specific styles. Do not add a new JS docking implementation. Verify rail icons, fixed actions, compact sizes, panel resizing, overflow and contrast in both themes. Search and editor components remain independent; follow the existing editor guide for document actions and persistence.

## 8. Verification and acceptance checklist

- [ ] Every original view and fixed action is represented, with stable IDs and allowed destinations.
- [ ] Default topology and splitter values match the plugin's reference behavior.
- [ ] Drag/drop both directions, same-rail order, invalid/foreign drops and per-view context-menu commands, focus and keyboard navigation work in the browser.
- [ ] Hiding/moving/reopening a panel preserves its component and does not lose drafts or close connections.
- [ ] Context replacement preserves domain ownership and correctly restores optional UI preferences; null context is supported.
- [ ] Reset layout, independent view reset, schema mismatch, stale revision, failed read/write and multi-user/multi-window isolation work.
- [ ] Minimize/maximize, temporary detach, close confirmation, accepted close, logout and plugin unload/reinstall release the appropriate resources.
- [ ] No old relocated imports, duplicate shared classes, old local layout persistence or redundant layout CSS remain.
- [ ] Plugin-specific permissions, external updates, drafts, document persistence and all regression tests still work.
- [ ] Maven verify, actual JaCoCo coverage (at least 80% in the required scopes), Sonar Quality Gate and real-browser checks pass; review critical uncovered branches.

Build the plugin against the aligned platform SNAPSHOT with its existing Maven verification command. Platform verification from the repository root:

```bash
mvn -B -f pacos-bom/pom.xml install
mvn -B -pl modules/pacos-core -am clean verify -Pcoverage-create-reports -Dpacos.e2e.skip=true -DworkingDir=./pacos
java scripts/WorkbenchCoverageCheck.java
```

The coverage checker enforces 80% line coverage separately for the Workbench packages in base, common and core. Branch coverage is reported. It is not a substitute for the plugin's own coverage and real UI checks. Do not claim parity from a successful compile alone.
