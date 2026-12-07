package org.pacos.base.component.tab;

import java.util.List;

/** Persistable ordering and selection; does not contain document data. */
public record EditorTabSnapshot<K>(List<K> keys, K selectedKey) {

    public EditorTabSnapshot {
        keys = List.copyOf(keys);
    }
}
