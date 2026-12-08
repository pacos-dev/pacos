package org.pacos.base.component.tab;

import java.util.Objects;

/** Revisioned JSON envelope; core never resolves plugin metadata types. */
public record TabSheetStateSnapshot(String revision, int schemaVersion, String json) {

    public TabSheetStateSnapshot {
        Objects.requireNonNull(revision, "revision");
        Objects.requireNonNull(json, "json");
        if (schemaVersion < 1) {
            throw new IllegalArgumentException("Schema version must be positive");
        }
    }
}
