package org.pacos.base.component.tab;

import org.pacos.base.component.tab.document.BatchResult;

/** Notification emitted after the component has updated its registry and selection. */
public record EditorTabEvent<K>(Kind kind, K key, K previousKey,
                                int previousIndex, int index, BatchResult<K> outcome, Origin origin) {

    public enum Origin {
        PROGRAMMATIC, TAB_HEADER, CONTEXT_MENU, ACTION_BAR, SHORTCUT, DRAG_AND_DROP, RESTORE, DOCUMENT
    }

    public EditorTabEvent(Kind kind, K key, K previousKey, int previousIndex,
            int index, BatchResult<K> outcome) {
        this(kind, key, previousKey, previousIndex, index, outcome, Origin.PROGRAMMATIC);
    }

    public enum Kind {
        OPENED, CLOSED, SELECTION_CHANGED, REORDERED, STATE_CHANGED,
        IDENTITY_CHANGED, BATCH_COMPLETED
    }
}
