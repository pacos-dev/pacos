# Unified search (#115) — initial implementation

Baseline: 191cde617f6c8f2f9faeec1dcf1bc2f7fc072c61 (Aura and shared workbench).
- ApiNity: preserve tree order, stable type/id, expansion and follow-selection. Existing collector searches names only.
- Database: preserve projected ancestor paths and canonical lazy row resolution. Push scope to metadata search, excluding columns before query where possible.
- Settings: preserve getSearchIndex compatibility and allowed-tab filtering. Fix group filtering and shallow result selection; refresh on plugin events.
- Workbench: optional adapter, use stable keys and await accepted select/openOrSelect under UI lock; preserve drafts, focus and dirty labels.
- FileViewer (radekpakula/FileViewer): independent streaming/line-based search, regex/case modes and incremental index; do not make addon depend on PacOS. Glogg repository was not accessible under the expected name; separate integration assessment remains open.

First implementation is additive: base contracts, literal matcher and per-view item-level controller. No Vaadin dependencies, existing APIs or plugin changes. Scope predicates are supplied to providers; providers are responsible for enforcing them. Index only explicitly authorized non-sensitive fields. Field ranges refer to UTF-16 offsets; unknown backend ranges use -1/-1. Field keys must be unique within an entry, and provider row keys unique in a result. Current controller rejects obsolete completions by generation, but does not cancel provider work. Item navigation is implemented first; occurrence navigation, target/reveal contracts, in-memory and lazy adapters, cancellation, UI shortcuts and styling are subsequent work. Do not mark audit or contract milestones complete before verification.
