package org.pacos.base.component.tab.document;

import java.util.List;

/** Ordered save outcomes and the terminal result of a batch operation. */
public record BatchResult<K>(Status status, List<Entry<K>> entries, List<String> warnings) {

    public enum Status {
        COMPLETED, COMMITTED_WITH_WARNING, CANCELLED, FAILED, BUSY, STALE
    }

    public BatchResult {
        entries = List.copyOf(entries);
        warnings = List.copyOf(warnings);
    }

    public BatchResult(Status status, List<Entry<K>> entries) {
        this(status, entries, List.of());
    }

    /** Indicates that the requested close has committed, including reconciliation warnings. */
    public boolean isCommittedClose() {
        return status == Status.COMPLETED || status == Status.COMMITTED_WITH_WARNING;
    }

    public record Entry<K>(K key, SaveResult<K> result) {
    }
}
