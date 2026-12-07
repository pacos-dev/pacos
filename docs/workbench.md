# PacosWorkbench — shared dockable workbench (issue #129)

Status: unreleased 3.7.0-SNAPSHOT API on the Workbench feature branch. See the [migration guide](../modules/pacos-common/docs/workbench-migration-guide.md), [optional view preferences](../modules/pacos-common/docs/workbench-view-preferences.md) and [architecture audit](workbench-architecture-audit.md). Examples describe the current API; consumer parity and browser verification remain release gates.

## Responsibility and module ownership

| Owner | Responsibility |
| --- | --- |
| pacos-base | Workbench definitions, positions, state, events, optional view-state contract and persistence SPI |
| pacos-common | PacosWorkbench, layout model, view registry, native Vaadin docking, rail actions, lifecycle coordination |
| pacos-core | User-scoped preference storage, revision checks, plugin namespace facade, managed window and plugin shutdown |
| pacos-theme | Shared workbench CSS for Aura light/dark themes |
| Plugin | Domain data, document lifecycle, draft recovery, permissions, view factories, optional preference DTOs and restoration timing |

The workbench is a per-window UI component, not a document manager or a generic database for plugins. Use one instance per window. Never share Vaadin components between view identities or windows. No JavaScript docking library is required.

## Built-in topologies

### STANDARD

```text
left rail | LEFT_TOP    | RIGHT_TOP    | right rail
          |-------------|--------------|
          | LEFT_BOTTOM | RIGHT_BOTTOM |
```

Four dock positions, three independent splitters: MAIN_HORIZONTAL (30%), LEFT_VERTICAL (50%), RIGHT_VERTICAL (50%). No fixed center. Appropriate for Database, ApiNity and Mock Server.

### EXTENDED

```text
left rail | LEFT_TOP    |             | RIGHT_TOP    | right rail
          |-------------| FIXED       |--------------|
          | LEFT_CENTER | CENTER      | RIGHT_CENTER |
          |-------------+-------------+--------------|
          | LEFT_BOTTOM       | RIGHT_BOTTOM        |
```

Six dock positions, non-dockable center, six splitters: LEFT_DOCK (20%), RIGHT_DOCK (80%), BOTTOM_DOCK (80%), LEFT_VERTICAL (50%), RIGHT_VERTICAL (50%), BOTTOM_HORIZONTAL (50%). Percentages describe the primary component of each native split, not absolute screen coordinates. This is the Automation topology. Empty dock regions collapse, and previously saved proportions are restored when both sides become visible.

Both topologies support one active view per dock position, with additional hidden views registered on the rail. Drag/drop and each view's native context menu use the same ordering
and movement model. Left-click toggles the view; right-click opens its Move up, Move down, Move to and Restore default layout commands. Move to offers only permitted positions;
unavailable moves are disabled. Restore default layout resets the entire docking layout, not the view's presentation state. No global Arrange panels button is present. Both rails
use the default workbench background, 38 px rail width and 34 px view buttons with 20 px icons. Plugins can restrict allowed positions and override splitter defaults. A visible
view moved to an occupied region replaces the active view there; a hidden view remains hidden when moved. Fixed rail actions are independent.

## Public contracts

All types below live in `org.pacos.base.component.workbench`:

| Type | Meaning |
| --- | --- |
| WorkbenchKey | Stable plugin/workbench/optional workspace identifier; platform resolves user |
| WorkbenchDefinition | Immutable topology, ordered view definitions and splitter defaults |
| WorkbenchViewDefinition | Stable ID, default position, allowed positions and initial visibility |
| WorkbenchView<C> | Label, fresh icon factory, workspace or contextual content factory |
| WorkbenchState | Immutable placements, orders, active views and splitter values |
| WorkbenchEvent | Committed transition kind, affected view/splitter and previous/current state |
| WorkbenchStateStore | User-scoped layout and optional view preference persistence |
| WorkbenchViewState<S> | Optional typed capture, restore, default state, version and scope |
| WorkbenchStateSnapshot / WorkbenchViewStateSnapshot | Stored state and optimistic revision |
| WorkbenchViewStateKey | Exact view preference identity including optional context scope |

The concrete component is `org.pacos.common.view.workbench.PacosWorkbench<C>`. The generic parameter C is a plugin-owned selection/context type, not a persisted domain model. Use Void for a workspace without contextual views.

## Minimal managed STANDARD workbench

The following example is a complete illustrative window class; supply your own WindowConfig and plugin ID matching the runtime namespace. It uses standard Vaadin content in place of domain components.

```java
import java.util.List;

import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.Span;

import org.pacos.base.component.workbench.WorkbenchDefinition;
import org.pacos.base.component.workbench.WorkbenchKey;
import org.pacos.base.component.workbench.WorkbenchPosition;
import org.pacos.base.component.workbench.WorkbenchStateStore;
import org.pacos.base.component.workbench.WorkbenchTopology;
import org.pacos.base.component.workbench.WorkbenchView;
import org.pacos.base.component.workbench.WorkbenchViewDefinition;
import org.pacos.base.window.DesktopWindow;
import org.pacos.base.window.config.WindowConfig;
import org.pacos.common.view.workbench.PacosWorkbench;
import org.pacos.theme.PacosSvgIcon;

public class ExampleWindow extends DesktopWindow {

    public ExampleWindow(WindowConfig config, WorkbenchStateStore store) {
        super(config);
        var topology = WorkbenchTopology.STANDARD;
        var definition = new WorkbenchDefinition(
                new WorkbenchKey("example-plugin", "main"), topology, List.of(
                        new WorkbenchViewDefinition("explorer", WorkbenchPosition.LEFT_TOP,
                                topology.positions(), true),
                        new WorkbenchViewDefinition("editor", WorkbenchPosition.RIGHT_TOP,
                                topology.positions(), true)));

        List<WorkbenchView<Void>> views = List.of(
                WorkbenchView.workspace("explorer", "Explorer",
                        PacosSvgIcon.SEARCH::create, () -> new Div(new Span("Explorer"))),
                WorkbenchView.workspace("editor", "Editor",
                        PacosSvgIcon.FILE_TEXT::create, () -> new Div(new Span("Editor"))));

        var workbench = PacosWorkbench.persisted(this, definition, views, store, null, null);
        workbench.addRailAction(WorkbenchPosition.LEFT_BOTTOM,
                new Button(PacosSvgIcon.SETTINGS.create(), event -> workbench.resetLayout()));
        add(workbench);
    }
}
```

Register exactly one presentation factory for each definition ID. IDs must be stable, nonblank and without surrounding whitespace; persistent key identifiers may not exceed 255 characters. Do not derive identity from translated labels, object hash codes or volatile session values. Inject the platform SPI from the plugin Spring context; do not instantiate core services or use a different plugin's key. For standalone testing without persistence, use the public constructors and explicitly dispose the component when finished.

## Context and lifecycle

A workspace factory creates a lazily materialized view. Once created, its component is retained while hidden or moved. A contextual factory receives the plugin's current context (possibly null). The plugin decides what to display for no selection, and whether to reuse its own document-owned components. Call `setContext(nextContext)` on selection changes. Equal contexts do not trigger rebinding. Old contextual components are removed from the registry on a successful change; domain cleanup and any per-document cache are owned by the plugin.

Use owner-bound persisted construction or bindToWindow(owner). This registers one-shot cleanup on definitive close, after the window close has been accepted. Do not dispose on minimize, maximize, ordinary view hiding or temporary Vaadin detach. Dispose before destroying resources needed by captureState. Window ownership and user-session identity are checked; a stale workbench cannot persist into a replacement user's session. Plugin shutdown drains managed windows before releasing the plugin context.

Definitive disposal is idempotent and can be requested from a view factory, preference callback or event listener. If a transition is already running, the workbench immediately rejects new operations and stops subsequent events, factories and preference operations. Structural cleanup finishes synchronously in the transition's `finally` block. In this exceptional path no fresh preference captures are attempted, because the plugin may already have released its domain resources. A completed persistence operation cannot be undone. Normal disposal still checkpoints opted-in materialized views for the original session.

All workbench operations, factories, state callbacks and listeners run under the owning UI/session lock. Do not call them directly from background threads; use the existing UI.access/lifecycle infrastructure. Factories, capture/restore and rendering callbacks must not recursively mutate the workbench. Listeners receive committed events in FIFO order and may initiate subsequent transitions. A failing listener does not suppress other listeners. Remove external subscriptions using their actual lifecycle registrations.

## Persistence and reset

Layout is saved synchronously after effective operations, including native splitter drag end. The store is keyed by user, plugin, workbench and optional workspace; guests retain local state only. Reconciliation removes obsolete view IDs, moves disallowed positions to defaults, normalizes rail order, retains supported splitter values and prioritizes previously active views over new defaults. Layout reset removes saved layout preferences and applies plugin defaults. It does not erase optional view state or domain data.

Optional `WorkbenchViewState<S>` uses an independent revision and JSON payload scoped by view and optional stable context. Restore is before first attachment; defer data-dependent or browser-dependent restoration within the plugin. Save occurs on hiding/replacement, explicit checkpoint and definitive teardown. Unchanged payloads are not written again. The core stores opaque JSON, validates its size (262144 Java characters) and version, and does not resolve plugin classes. Never store credentials, query/request payloads, unsaved documents or domain aggregates. Use defaultState() to opt into independent reset. See the [view-state guide](../modules/pacos-common/docs/workbench-view-preferences.md).

Concurrent windows use expected revisions, not unconditional last-write-wins. A stale window retains local layout but its conflicting persistence is suspended until reopening. Read failures do not cause blind overwrites. An unreadable layout uses defaults; known corrupt view data can be explicitly reset if the view provides defaults and the revision was loaded. Uninstall/reinstall preserves settings; explicit scoped deletion is available through the SPI. Do not create unbounded transient context scopes.

## Programmatic operations

| Operation | Behavior |
| --- | --- |
| state() | Current immutable local layout |
| activateView(id), hideView(id), toggleView(id) | Visibility without document close |
| moveView(id, position, finalIndex) | Final zero-based index after removal from source; index beyond end appends |
| resize(splitter, percent) | Supported splitter; finite percentage strictly between 0 and 100 |
| resetLayout() | Plugin defaults; independent of view preferences |
| addRailAction(position, component) | Fixed action in registration order; returns removable Registration |
| addWorkbenchListener(listener) | Removable subscription to effective committed layout transitions |
| setContext(context) | Rebind contextual views only |
| saveViewState(id), resetViewState(id) | Optional instantiated view checkpoint/reset; no docking change |
| bindToWindow(owner), dispose() | Definitive owner-bound or explicit cleanup |

Use PacosEditorTabSheet for documents and SearchBinding for search. They are independent shared components that can live inside docked views or the fixed center. The workbench does not persist open tabs, search results or documents. See [editor integration](editor-workbench.md).

### Drop targets in empty rail regions

Unused rail space is split between adjacent regions; dropping in either half appends to that region, including empty groups. There is no trailing spacer below bottom buttons. The
native drop event resolves the actual source component against the current workbench's registry. Native Vaadin drag-over classes highlight permitted destinations during a drag,
including empty groups. Existing button targets still support insertion before a view. Cross-workbench and forbidden drops remain rejected by the server.
