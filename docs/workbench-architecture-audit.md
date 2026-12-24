# PacosWorkbench architecture (#129)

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

No platform branch may depend on a plugin-specific class. No global cache of live components or plugin-defined DTOs. Existing Search and EditorTabSheet concrete components remain
in common; shared public contracts reside in base.

## Runtime invariants

- A factory cannot assign one materialized component to multiple view identities, including hidden views, or steal a component with an unrelated parent. Fixed center and rail action ownership are separate. Candidate resolution precedes layout mutation; failed factories retain the previous layout.
- Reentrant mutations while a view is being materialized/checkpointed/rendered are rejected. Listener-generated transitions are delivered in FIFO order after the prior event to avoid reversing the event stream; a failing listener does not suppress others.
- Explicit disposal clears view registries, listeners and window-owned mapper references. Temporary detach and docking changes are not definitive disposal. Plugins still own domain cleanup and must call dispose() after close acceptance, before destroying their own resources.
- Layout and optional view preference storage have separate services, shared owner/revision policy, independent revisions and unique database constraints. Normal plugin injection receives a namespace-bound facade via PluginRuntimeFactory; this is a guard against accidental cross-plugin access, not an adversarial JVM sandbox.
- Restore retains previously visible views ahead of newly introduced defaults. An instance's optional state scope cannot change silently.
- View JSON must be valid and at most 262144 Java characters (presentation preferences only, not request payloads/documents). Core decodes only neutral JSON; plugin type decoding remains window-local.
- Preference persistence is synchronous under the owning UI lock. Independent windows use optimistic revisions, not live synchronization. Layout reset does not delete view
  preferences.
- Definitive close during a transition enters DISPOSING immediately and completes structural cleanup at the next safe boundary. Temporary detach and minimize do not dispose the
  workbench.
- View context menus provide movement, docking and layout reset. Plugin-owned fixed actions remain independent.
