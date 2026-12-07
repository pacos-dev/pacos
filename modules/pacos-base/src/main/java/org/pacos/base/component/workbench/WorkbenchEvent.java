package org.pacos.base.component.workbench;

import java.util.Objects;

/** Notification of one committed UI layout transition; carries immutable before/after state. */
public record WorkbenchEvent(Kind kind, String viewId, WorkbenchSplitter splitter,
                             WorkbenchState previous, WorkbenchState current) {

    public enum Kind {
        ACTIVATED, HIDDEN, MOVED, RESIZED, RESET
    }

    public WorkbenchEvent {
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(previous, "previous");
        Objects.requireNonNull(current, "current");
    }
}
