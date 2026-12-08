package org.pacos.base.component.tab;

import java.util.Optional;

/**
 * Independent persistence for the current authenticated user's tab sheets.
 * Runtime binds the plugin namespace. Null expected revision means absent state.
 * Guests do not persist data. Stale revisions are rejected.
 */
public interface TabSheetStateStore {

    int MAX_JSON_LENGTH = 262_144;

    Optional<TabSheetStateSnapshot> load(TabSheetStateKey key);

    /** Saves an ordered TabSheetState JSON envelope and returns its new revision. */
    String save(TabSheetStateKey key, int schemaVersion, String json, String expectedRevision);

    void reset(TabSheetStateKey key, String expectedRevision);
}
