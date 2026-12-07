package org.pacos.base.component.workbench;

import java.util.Objects;

/**
 * Stored preference revision and layout. A null state denotes unreadable or unsupported
 * persisted data; the revision is retained so the user can safely replace it.
 */
public record WorkbenchStateSnapshot(String revision, WorkbenchState state) {

    public WorkbenchStateSnapshot {
        Objects.requireNonNull(revision, "revision");
    }
}
