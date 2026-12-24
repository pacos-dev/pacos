# Shared editor workbench (#114)

The shared editor contracts reside in `pacos-base`; `PacosEditorTabSheet` and `PacosEditableGrid` reside in `pacos-common`. They are independent components. Consumers own domain
persistence, permissions, validation and document state.

The internal reference consumers are PanelVariable and Settings Global Variables. Stable document keys preserve drafts; guarded save and close operations coordinate persistence and
UI state. Definitive disposal releases subscriptions and document resources. `VariableGrid` is deprecated, not removed.

See the [editor workbench guide](editor-workbench.md), [consumer migration guide](../modules/pacos-common/docs/editor-workbench-migration-guide.md)
and [editable grid reference](../modules/pacos-common/docs/pacos-editable-grid.md).
