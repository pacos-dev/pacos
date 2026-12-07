package org.pacos.base.component.workbench;

import java.util.Objects;

/**
 * Notification of one committed UI layout transition; carries immutable before/after state.
 * Events describe the local UI transition, not confirmation of successful database storage.
 *
 * @param kind operation that changed the layout
 * @param viewId affected view, or null for resize and reset
 * @param splitter affected splitter, or null for view operations and reset
 * @param previous state before the transition
 * @param current state after the transition
 */
public record WorkbenchEvent(Kind kind, String viewId, WorkbenchSplitter splitter,
                             WorkbenchState previous, WorkbenchState current) {

    /** Effective layout operations; no event is required for an unchanged layout. */
    public enum Kind {
        ACTIVATED, HIDDEN, MOVED, RESIZED, RESET
    }

    public WorkbenchEvent {
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(previous, "previous");
        Objects.requireNonNull(current, "current");
    }
}
