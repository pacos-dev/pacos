package org.pacos.base.component.tab;

import java.util.List;

/** Immutable aggregate of open documents with unsaved or recoverable changes. */
public record EditorWorkspaceState<K>(List<K> unsavedKeys) {

    public EditorWorkspaceState {
        unsavedKeys = List.copyOf(unsavedKeys);
    }

    public boolean hasUnsavedChanges() {
        return !unsavedKeys.isEmpty();
    }
}
