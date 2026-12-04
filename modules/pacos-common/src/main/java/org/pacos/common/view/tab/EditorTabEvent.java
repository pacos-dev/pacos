package org.pacos.common.view.tab;

import org.pacos.common.view.tab.document.BatchResult;

/** Notification emitted after the component has updated its registry and selection. */
public record EditorTabEvent<K>(Kind kind, K key, K previousKey,
                                int previousIndex, int index, BatchResult<K> outcome) {

    public enum Kind {
        OPENED, CLOSED, SELECTION_CHANGED, REORDERED, STATE_CHANGED,
        IDENTITY_CHANGED, BATCH_COMPLETED
    }
}
