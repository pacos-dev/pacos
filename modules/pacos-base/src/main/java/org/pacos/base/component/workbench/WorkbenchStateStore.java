package org.pacos.base.component.workbench;

import java.util.Optional;

/**
 * Platform-owned persistence for the current user's layout and optional view preferences.
 * The plugin runtime supplies a namespace-bound implementation. Operations are synchronous,
 * resolve the authenticated session owner, and use independent optimistic revisions for
 * layout and each view scope. A null expected revision means no stored row.
 * Guests do not persist shared preferences.
 */
public interface WorkbenchStateStore {

    /**
     * Loads the current user's layout snapshot.
     *
     * @param key owning layout namespace
     * @return stored snapshot (possibly with null decoded state), or empty if absent
     */
    Optional<WorkbenchStateSnapshot> load(WorkbenchKey key);

    /**
     * Saves preferences only if the expected revision still matches.
     *
     * @param key owning layout namespace
     * @param state immutable layout state
     * @param expectedRevision last observed revision, or null for an absent record
     * @return new opaque revision
     * @throws java.util.ConcurrentModificationException if another window changed the record
     */
    String save(WorkbenchKey key, WorkbenchState state, String expectedRevision);

    /**
     * Removes layout preferences without deleting individual view preferences.
     *
     * @param key owning layout namespace
     * @param expectedRevision last observed revision, or null for an absent record
     * @throws java.util.ConcurrentModificationException if the revision no longer matches
     */
    void reset(WorkbenchKey key, String expectedRevision);

    /**
     * Loads optional presentation preferences for an individual view.
     *
     * @param key exact view preference identity
     * @return stored versioned JSON snapshot, or empty if absent
     */
    Optional<WorkbenchViewStateSnapshot> loadView(WorkbenchViewStateKey key);

    /**
     * Saves a neutral view payload using its independent expected revision.
     *
     * @param key exact view preference identity
     * @param version positive plugin-defined schema version
     * @param json valid JSON presentation preferences, at most 262144 Java characters
     * @param expectedRevision last observed revision, or null for an absent record
     * @return new opaque revision
     * @throws java.util.ConcurrentModificationException if another window changed the record
     */
    String saveView(WorkbenchViewStateKey key, int version, String json, String expectedRevision);

    /**
     * Deletes only the selected view and scope if its revision still matches.
     *
     * @param key exact view preference identity
     * @param expectedRevision last observed revision, or null for an absent record
     * @throws java.util.ConcurrentModificationException if the revision no longer matches
     */
    void resetView(WorkbenchViewStateKey key, String expectedRevision);
}
