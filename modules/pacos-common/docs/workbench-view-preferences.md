# Optional workbench view preferences

Workbench layout preferences and view presentation preferences are independent. The former describe docking, ordering, visibility and splitters. The latter are opt-in and never required to register a view.

Implement the contract in a plugin-owned component:

```java
public class ExplorerView extends Div implements WorkbenchViewState<ExplorerPreferences> {

    @Override
    public Class<ExplorerPreferences> stateType() {
        return ExplorerPreferences.class;
    }

    @Override
    public ExplorerPreferences captureState() {
        return new ExplorerPreferences(showHiddenFiles);
    }

    @Override
    public void restoreState(ExplorerPreferences state) {
        setShowHiddenFiles(state.showHiddenFiles());
    }
}

public record ExplorerPreferences(boolean showHiddenFiles) {
}
```

Import WorkbenchViewState from org.pacos.base.component.workbench. Use PacosWorkbench.persisted(owner, ...) with the owning DesktopWindow and platform WorkbenchStateStore. Components that do not implement this interface never read or write view preferences. The plugin owns the DTO, validation, data availability, and application of the restored preferences; the platform treats serialized state as opaque JSON and does not instantiate plugin types in core.

## Lifecycle

- A materialized view is restored before its first attachment. If restoration requires asynchronously loaded rows or a live browser, the plugin must defer application until those dependencies are ready.
- Hiding a visible view captures preferences without destroying its component. Moving a visible view preserves the same instance and does not force a checkpoint.
- Replacing a contextual view checkpoints the outgoing instance; the replacement restores its own preferences. The default scope is shared across contexts. Override stateScope() with a stable identifier if separate presentation profiles are needed.
- saveViewState(viewId) explicitly checkpoints an already instantiated view. Returning null from captureState skips saving.
- Definitive workbench disposal checkpoints materialized views before releasing references. Use the owner-bound factory (or bindToWindow(owner)) to register definitive cleanup before plugin resources are destroyed. A standalone workbench without an owner must call dispose() explicitly. Temporary detach is not disposal.
- Increment stateVersion() on incompatible preference changes. An incompatible saved version is not restored; a later checkpoint can replace it.
- Layout reset does not delete view preferences. View preferences have independent optimistic revisions. A conflict suspends writes for the affected component instance; reopening reloads the latest stored value.
- A storage or restoration failure must not stop other views or the workbench from opening.

Store only small UI preferences. Do not store credentials, query/request payloads, unsaved documents, connections, execution state, or domain aggregates. The plugin remains responsible for all domain persistence. Guest sessions have no persistent preferences.

## Reset and session ownership

Implement `defaultState()` to opt into independent live reset. The plugin decides the default DTO; null disables live reset. Call `workbench.resetViewState(viewId)` to remove the exact persisted view scope using its expected revision and apply the defaults. This does not reset docking or other views. A corrupt payload can be reset when its revision was successfully loaded; stale/unknown revisions cannot be deleted blindly. Explicit `WorkbenchStateStore.resetView(key, revision)` can remove a known obsolete scope. Preferences survive uninstall/reinstall by default. The platform rejects mutations from workbenches belonging to an expired user session and will not save their state into a new user's session.

### Reentrant close

If `captureState()`, `restoreState()` or another view callback requests definitive window closure during an active transition, subsequent preference work is skipped and teardown finishes synchronously as the transition unwinds. Normal disposal checkpoints materialized views; deferred disposal does not call capture again against potentially closed plugin resources. Already completed storage operations remain committed.
