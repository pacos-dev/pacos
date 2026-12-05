package org.pacos.common.view.grid;

/** A user mutation of an editable grid row. Programmatic loading emits no mutation. */
public record EditableGridEvent<T, K>(Kind kind, K key, T row) {

    public enum Kind {
        ADDED, REMOVED, EDITED
    }
}
