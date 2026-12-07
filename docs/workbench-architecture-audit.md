# PacosWorkbench architecture review — #129

Scope: platform feature branch, before the first consumer migration. Reviewed architecture, engineering-rules, clean-code, lifecycle-and-ui, plugin-runtime, security-and-platform, change-impact, naming-and-structure, testing and commit-review skills. The source of truth is the feature branch; this is an implementation review, not a release approval.

## Ownership

| Module / component | Responsibility |
| --- | --- |
| pacos-base | Plugin-facing definitions, neutral layout state, events, optional typed view preferences and storage SPI |
| pacos-common / PacosWorkbench | Composition and coordination of layout transitions; no domain persistence |
| WorkbenchLayoutModel | Pure layout transitions and preference reconciliation |
| WorkbenchViewRegistry | Instance ownership, lazy resolution, contextual replacement, checkpoint coordination |
| WorkbenchContentLayout | Native Vaadin dock tree and splitter visibility |
| WorkbenchMenu | Native drag targets, dock rails, fixed actions |
| WorkbenchEventPublisher | Ordered delivery of committed events, listener registration and removal |
| WorkbenchPreferenceBinding | Window-local layout revisions, storage conflict/failure recovery |
| WorkbenchViewPreferences | Window-local optional view preference codec/checkpoints |
| pacos-core / WorkbenchPreferenceService | Layout persistence and SPI facade |
| WorkbenchViewPreferenceService | Independent opaque view preference persistence |
| WorkbenchPreferenceAccess | Current session owner, validation, owner lock and revision checks |
| PluginWorkbenchStateStore | Plugin-runtime namespace guard |
| pacos-theme | Shared Aura-compatible styles |
| Plugin | Domain resources, permissions, documents/drafts, view factories, typed state validation and restoration timing |

No platform branch may depend on a plugin-specific class. No global cache of live components or plugin-defined DTOs. Existing Search and EditorTabSheet concrete components remain in common; shared public contracts reside in base. There is no source/binary compatibility requirement for the SNAPSHOT contracts in scope.

## Addressed in the audit

- A factory cannot assign one materialized component to multiple view identities, including hidden views, or steal a component with an unrelated parent. Fixed center and rail action ownership are separate. Candidate resolution precedes layout mutation; failed factories retain the previous layout.
- Reentrant mutations while a view is being materialized/checkpointed/rendered are rejected. Listener-generated transitions are delivered in FIFO order after the prior event to avoid reversing the event stream; a failing listener does not suppress others.
- Explicit disposal clears view registries, listeners and window-owned mapper references. Temporary detach and docking changes are not definitive disposal. Plugins still own domain cleanup and must call dispose() after close acceptance, before destroying their own resources.
- Layout and optional view preference storage have separate services, shared owner/revision policy, independent revisions and unique database constraints. Normal plugin injection receives a namespace-bound facade via PluginRuntimeFactory; this is a guard against accidental cross-plugin access, not an adversarial JVM sandbox.
- Restore retains previously visible views ahead of newly introduced defaults. An instance's optional state scope cannot change silently.
- View JSON must be valid and at most 262144 Java characters (presentation preferences only, not request payloads/documents). Core decodes only neutral JSON; plugin type decoding remains window-local.
- Existing unit/component tests were supplemented by ownership, failed transition, listener ordering, namespace, input validation, independent user/session and database checks. Concurrent transaction tests use independent threads and transactions; migration tests execute the actual new SQL on HSQLDB with a pre-existing user schema.
- Coverage gate uses actual JaCoCo package LINE counters for Workbench in base, common and core separately, with 80% required in each. BRANCH coverage is also reported. Missing reports/no executable lines fail the gate. The same JDK-only check runs in Jenkins and GitHub Actions. Its 80% pass, 79% failure, and missing-report failure were exercised locally using synthetic reports; that does not establish PacOS coverage.

## Remaining acceptance checks / risk register

P0 before platform merge:
- Successful full Maven verify and actual coverage >=80% in each Workbench module, not an estimate; review uncovered branches in critical small classes. Last known earlier green build only covered contracts/pure model. Obtain diagnostic logs if build fails.
- Run the new real-concurrency and SQL migration tests; separately verify full Flyway upgrade from the previous production schema (the SQL test isolates the two new migrations, not all historical migrations).
- Real browser checks: splitter collapse/restore, layout reparenting, pointer drag and drop both directions/cross-rail, invalid/foreign drops, fixed actions, resize/maximize/minimize, focus and narrow window behavior. Native component tests are not browser evidence.
- Decision: keep synchronous preference persistence under the owning UI lock. Small preference writes against the existing local database do not justify introducing executors, queues or eventual consistency. Database incidents are handled by existing error paths. No asynchronous persistence is planned.
- Verify plugin window close acceptance, session logout/invalidation and plugin unload/reinstall release all live references. A retained window must never save into a different logged-in user's namespace. Factory failure is handled before layout mutation; browser attach/detach callback failures and actual plugin lifecycles must be tested separately.

P1 before declaring consumer parity:
- Compare the Automation extended topology rail alignment and context ownership with real BPMN/editor/execution views. Document that a context whose equals() does not change needs an explicit new context identity when rebinding. Optional view state is not document restoration.
- Verify downstream imports across all actual Search and EditorTabSheet consumers. No compatibility adapters; publish aligned SNAPSHOT only after verification. Migrate Database then Automation then ApiNity. Mock Server remains paused.
- Expose an accessible keyboard alternative to pointer drag-and-drop (context-menu movement or keyboard controls), focus restoration and clear active-view labels; fixed rail actions must preserve independent keyboard behavior. Determine layout reset UI with consumers.
- Define opt-in view state recovery/reset independently of layout reset, including corrupt preference JSON and obsolete view state scopes; currently failed restore suspends writes for that component, and incompatible state versions may be replaced at a later checkpoint.
- Verify same-user multi-window policy at product level: the first successful revision wins; stale windows retain their local UI, but cannot overwrite the newer persisted revision until reopen. Layout reset intentionally does not delete view state. Decide whether live synchronization or a merge of independent view moves is actually required.
- Review retention and user-facing cleanup for removed plugins/workspaces and document-scoped presentation preferences; user deletion cascades in production schema. Uninstall/reinstall should keep preferences by default unless user explicitly requests removal. Do not retain domain data or credentials in view snapshots.
- Decide whether a versioned schema migration for future view-state changes is needed. No import of legacy SNAPSHOT workbench settings.

No merge or release approval follows from this audit until the above blocking checks and the CI quality gate pass.

## Follow-up lifecycle and P1 implementation

- Managed DesktopWindow exposes one-shot definitive close actions; `PacosWorkbench.persisted(owner, ...)` binds teardown and keeps minimized windows alive. Window manager clears window registries on logout. User session destruction closes all UI owners before removing authentication and drops stale UI ownership after UI restoration. Old workbenches reject mutations after a session identity change and dispose without saving into the replacement session.
- Plugin shutdown blocks new registered window creation, closes matching windows under their session locks and waits for acknowledgement on the lifecycle worker before closing the Spring context/classloader. If any session does not acknowledge within 10 seconds or a matching window remains, stop fails and re-enables window creation; no indefinite wait and no asynchronous preference writes. The normal uninstall/update sequence awaits stop on a worker; direct removal from a UI lock with other sessions is rejected rather than waiting on them. Existing non-window plugin extensions retain their current lifecycle.
- `resetViewState(id)` supports independently clearing the selected materialized view and restoring plugin-defined `defaultState()`; null means unsupported. Known corrupt state can be reset using its loaded revision; unknown or stale revisions cannot erase newer data. An explicit `resetView` SPI deletes an exact key/scope, not another layout or plugin. Keep preferences on uninstall/reinstall; no automatic deletion of obsolete workspace or document keys without an explicit plugin/user policy.
- Added a native Arrange panels button on the right rail with Move up/down, allowed docking destinations and Reset layout. Commands use the same layout model as DnD. Actual focus and keyboard navigation must still be verified in the browser.
- Added tests for window close/minimize, multi-UI logout, plugin window shutdown and its queue acknowledgement, stop rejection, session replacement, plugin opening guard, view reset/recovery and arrangement commands. The earlier concurrent transaction tests remain in place. Actual Maven results and package coverage still pending; the prior build #23 failed and GitHub did not expose its Maven diagnostics.

## Reentrant teardown follow-up

- A definitive close requested during a transition now moves the workbench to DISPOSING immediately instead of throwing from the transition guard. No new layout operations or events are accepted. Candidate view creation, preference callbacks and dock rendering stop at the next safe boundary; structural cleanup runs synchronously from the transition's finally block, including when a factory fails. Deferred disposal deliberately skips fresh capture calls and further persistence; a storage operation that already started is not rolled back. Normal disposal still captures preferences for the original session. Added seven regression tests covering owner-close during factory execution, failed factory, context replacement, listener delivery, capture/restore callbacks and recursive normal disposal. CI and coverage must confirm the new code.
- Product decision: retain independent per-window local layouts and optimistic preference revisions; no live cross-window synchronization. The existing conflict notification and
  reopening behavior are intentional. The native per-view context menus replace the original global Arrange menu and provide the movement and layout-reset commands. Keyboard and
  focus verification remains a real-browser acceptance check.

## Rail UI refinement

The standalone Arrange panels control has been removed. Each view button retains left-click activation and native drag/drop, and owns a right-click context menu with relative
movement, allowed docking destinations and Restore default layout. Menus are released on disposal; fixed plugin rail actions are unchanged. Shared Aura styling uses the default
workbench surface, 38 px rails and 34 px buttons with 20 px icons. Actual browser rendering and keyboard behavior must be verified.
