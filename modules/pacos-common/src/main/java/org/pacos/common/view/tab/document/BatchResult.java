package org.pacos.common.view.tab.document;

import java.util.List;

/** Ordered save outcomes and the terminal result of a batch operation. */
public record BatchResult<K>(Status status, List<Entry<K>> entries) {

    public enum Status {
        COMPLETED, CANCELLED, FAILED, BUSY, STALE
    }

    public BatchResult {
        entries = List.copyOf(entries);
    }

    public record Entry<K>(K key, SaveResult<K> result) {
    }
}
