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

    /** Loads optional presentation preferences for an individual view. */
    Optional<WorkbenchViewStateSnapshot> loadView(WorkbenchViewStateKey key);

    /** Saves a neutral view payload using its independent expected revision. */
    String saveView(WorkbenchViewStateKey key, int version, String json, String expectedRevision);

    /** Deletes only the selected view and scope if its revision still matches. */
    void resetView(WorkbenchViewStateKey key, String expectedRevision);
}
