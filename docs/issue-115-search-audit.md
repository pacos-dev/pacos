# Unified search (#115) — initial implementation

Baseline: 191cde617f6c8f2f9faeec1dcf1bc2f7fc072c61 (Aura and shared workbench).
- ApiNity: preserve tree order, stable type/id, expansion and follow-selection. Existing collector searches names only.
- Database: preserve projected ancestor paths and canonical lazy row resolution. Push scope to metadata search, excluding columns before query where possible.
- Settings: preserve getSearchIndex compatibility and allowed-tab filtering. Fix group filtering and shallow result selection; refresh on plugin events.
- Workbench: optional adapter, use stable keys and await accepted select/openOrSelect under UI lock; preserve drafts, focus and dirty labels.
- Glogg and FileViewer are explicitly out of scope by owner decision; FileViewer remains an independent Vaadin addon.

First implementation is additive: base contracts, literal matcher and per-view item-level controller. No Vaadin dependencies, existing APIs or plugin changes. Scope predicates are supplied to providers; providers are responsible for enforcing them. Index only explicitly authorized non-sensitive fields. Field ranges refer to UTF-16 offsets; unknown backend ranges use -1/-1. Field keys must be unique within an entry, and provider row keys unique in a result. Current controller rejects obsolete completions by generation, but does not cancel provider work. Item navigation is implemented first; occurrence navigation, target/reveal contracts, in-memory and lazy adapters, cancellation, UI shortcuts and styling are subsequent work. Do not mark audit or contract milestones complete before verification.

## Grid and tree adapter implementation

SearchMatch now carries the root-to-parent stable key path. The old three-argument constructor remains valid for flat providers. Lazy tree providers must return ancestor keys (not just the matched leaf) and enforce scope before metadata access. InMemorySearchProvider traverses an authorized source in preorder, uses separate row/content extractors and does not request excluded descendants or content. SearchVisibility distinguishes inactive filtering from active zero matches. Ancestors are visible in filter mode but are not matches unless independently indexed.

GridSearchAdapter decorates consumer-owned labels and synchronizes client selections without replacing the data provider. Use InMemorySearchFilter with a stable ListDataProvider or TreeDataProvider, or supply a dedicated visibility callback for a configurable/lazy provider. Do not mix independent writes to the same provider filter without a dedicated filter-combining policy. Supply authorized rows and preserve business visibility in the search source; a search filter must never grant access to data. Pending and failed searches clear old highlights and restrictions. TreeGridSearchAdapter validates canonical paths and expands ancestors; lazy consumers retain control over path resolution and index-based scrolling.

SearchResultRenderer accepts freshly created text-only labels (icons remain outside), validates exact literal ranges, preserves existing classes, highlights only ROW fields, and optionally appends the secondary +N suffix for CONTENT occurrences. Mark a single primary label per row to avoid duplicated counts. Unknown backend ranges remain unhighlighted until the provider exposes exact ranges. Search modes and selection, scroll, expansion and count options are independent. Browser verification, Maven tests, coverage, complete binding and editor activation integration remain outstanding.

## Search binding and editor integration

SearchBinding.grid/tree creates a per-view toolbar, controller, adapter and activation pipeline. Use create for lazy canonical navigation and optional editor composition. Add bar() to the layout, decorate newly constructed row labels through decorateLabel, refresh after domain changes, and close on definitive removal. The owner supplies a UI-lock executor and authorized source/filter. Temporary owner detach clears results and invalidates pending operations; reattach searches the retained query. Client selection updates the cursor without triggering another activation.

EditorSearchAdapter composes a row target with PacosEditorTabSheet using public stable-key methods, reuses existing documents, waits for selection acceptance and verifies the selected key before revealing content. Item mode reveals the first content occurrence; occurrence mode reveals the selected content occurrence only. Consumer callbacks own nested field/section mapping (including external editors) and must check the supplied guard before deferred UI mutations. A selection already started cannot be rolled back solely by search; stale completion must not highlight content. No save or close commands are issued. Integration and browser verification remain necessary.

## Settings migration

MenuGrid is the first platform consumer. The common binding is installed in its hierarchy column header. Search uses authorized settings tabs and legacy keyword indexes without instantiating pages. A null getSearchIndex still opts out, in accordance with the public contract; groups serve as ancestor paths rather than independent results. Navigation uses item mode, preserves dirty labels and clears the query on explicit selectTab. Existing cached pages remain owner-managed; content highlighting is restricted to the active settings page rather than the entire split layout. Suffix counts are disabled because aggregated keywords do not represent exact visible occurrences. The synchronous in-memory provider runs under the existing Settings UI event/session lock. No plugin API changes are required.

## Settings stabilization

Manual verification confirmed independent content highlighting on query changes and the illustrated no-results view. The experimental CSS Custom Highlight API was removed; the existing TextHighlighter is retained with shared yellow palette. Binding state notifications remain independent of activation. Grid adapters avoid reapplying an unchanged visibility filter; renderer refresh still occurs for changed query/matches. Editor document resolution now receives the specific content occurrence, enabling multiple documents per row. Navigation DOM listener registrations are removed on close. Maven failures and coverage require actual build reports; plugin migrations remain outstanding.
