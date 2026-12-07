package org.pacos.base.component.workbench;

import java.util.Objects;

/**
 * Neutral serialized view preferences; core never resolves plugin-defined Java types.
 *
 * @param revision non-null opaque expected revision
 * @param version positive plugin-defined state schema version
 * @param json non-null serialized presentation preference payload
 */
public record WorkbenchViewStateSnapshot(String revision, int version, String json) {

    public WorkbenchViewStateSnapshot {
        Objects.requireNonNull(revision, "revision");
        Objects.requireNonNull(json, "json");
        if (version < 1) {
            throw new IllegalArgumentException("View state version must be positive");
        }
    }
}
