package org.pacos.base.component.workbench;

import java.util.Objects;

/**
 * Stored preference revision and layout. A null state denotes unreadable or unsupported
 * persisted data; the revision is retained so the user can safely replace it.
 *
 * @param revision non-null opaque expected revision for the next update or reset
 * @param state decoded layout, or null when the persisted payload cannot be used
 */
public record WorkbenchStateSnapshot(String revision, WorkbenchState state) {

    public WorkbenchStateSnapshot {
        Objects.requireNonNull(revision, "revision");
    }
}
