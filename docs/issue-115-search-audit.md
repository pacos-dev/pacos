# Unified search (#115)

Search is per view. Providers enforce authorization and scope before accessing data. Field ranges use UTF-16 offsets; unknown ranges use -1/-1. Stable row keys and field keys must
be unique. Obsolete completions must not update the current view.

## Grid and tree adapters

SearchMatch carries the root-to-parent stable key path. The old three-argument constructor remains valid for flat providers. Lazy tree providers must return ancestor keys (not just
the matched leaf) and enforce scope before metadata access. InMemorySearchProvider traverses an authorized source in preorder, uses separate row/content extractors and does not
request excluded descendants or content. SearchVisibility distinguishes inactive filtering from active zero matches. Ancestors are visible in filter mode but are not matches unless
independently indexed.

GridSearchAdapter decorates consumer-owned labels and synchronizes client selections without replacing the data provider. Use InMemorySearchFilter with a stable ListDataProvider or TreeDataProvider, or supply a dedicated visibility callback for a configurable/lazy provider. Do not mix independent writes to the same provider filter without a dedicated filter-combining policy. Supply authorized rows and preserve business visibility in the search source; a search filter must never grant access to data. Pending and failed searches clear old highlights and restrictions. TreeGridSearchAdapter validates canonical paths and expands ancestors; lazy consumers retain control over path resolution and index-based scrolling.

SearchResultRenderer accepts freshly created text-only labels (icons remain outside), validates exact literal ranges, preserves existing classes, highlights only ROW fields, and
optionally appends the secondary +N suffix for CONTENT occurrences. Mark a single primary label per row to avoid duplicated counts. Unknown backend ranges remain unhighlighted
until the provider exposes exact ranges. Search modes and selection, scroll, expansion and count options are independent.

## Search binding and editor integration

SearchBinding.grid/tree creates a per-view toolbar, controller, adapter and activation pipeline. Use create for lazy canonical navigation and optional editor composition. Add bar() to the layout, decorate newly constructed row labels through decorateLabel, refresh after domain changes, and close on definitive removal. The owner supplies a UI-lock executor and authorized source/filter. Temporary owner detach clears results and invalidates pending operations; reattach searches the retained query. Client selection updates the cursor without triggering another activation.

EditorSearchAdapter composes a row target with PacosEditorTabSheet using public stable-key methods, reuses existing documents, waits for selection acceptance and verifies the
selected key before revealing content. Item mode reveals the first content occurrence; occurrence mode reveals the selected content occurrence only. Consumer callbacks own nested
field/section mapping (including external editors) and must check the supplied guard before deferred UI mutations. A selection already started cannot be rolled back solely by
search; stale completion must not highlight content. No save or close commands are issued.

## Settings integration

MenuGrid uses the shared search binding. The common binding is installed in its hierarchy column header. Search uses authorized settings tabs and legacy keyword indexes without
instantiating pages. A null getSearchIndex still opts out, in accordance with the public contract; groups serve as ancestor paths rather than independent results. Navigation uses
item mode, preserves dirty labels and clears the query on explicit selectTab. Existing cached pages remain owner-managed; content highlighting is restricted to the active settings
page rather than the entire split layout. Suffix counts are disabled because aggregated keywords do not represent exact visible occurrences. The synchronous in-memory provider runs
under the existing Settings UI event/session lock. No plugin API changes are required.

## Search behavior

Text highlighting uses TextHighlighter and the shared yellow palette. Binding state notifications are independent of activation. Grid adapters avoid reapplying unchanged filters.
Editor document resolution receives the specific content occurrence. Navigation DOM listeners are removed on close.
