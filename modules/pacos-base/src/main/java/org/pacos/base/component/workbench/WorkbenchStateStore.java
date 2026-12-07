package org.pacos.base.component.workbench;

import java.util.Optional;

/** Platform-owned persistence for the current user's layout preferences. */
public interface WorkbenchStateStore {

    Optional<WorkbenchStateSnapshot> load(WorkbenchKey key);

    /**
     * Saves preferences only if the expected revision still matches. A null revision
     * denotes an absent record. Returns the new revision. Conflicting writes are rejected.
     */
    String save(WorkbenchKey key, WorkbenchState state, String expectedRevision);

    /** Removes preferences only if the expected revision still matches. */
    void reset(WorkbenchKey key, String expectedRevision);
}
