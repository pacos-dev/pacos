package org.pacos.base.component.workbench;

/**
 * Optional presentation preference contract implemented by a dockable component.
 * The plugin owns the state type and restoration logic. Only small, JSON-compatible
 * UI preferences belong here, never credentials, domain objects, documents or drafts.
 */
public interface WorkbenchViewState<S> {

    /** Explicit type used to decode stored preferences without polymorphic class metadata. */
    Class<S> stateType();

    /** Captures the current preferences; null skips saving. */
    S captureState();

    /** Applies previously captured preferences; the component owns data-loading timing. */
    void restoreState(S state);

    /**
     * Optional default preferences for an explicit reset. Null means the view
     * does not support live reset; the platform must not invent its defaults.
     */
    default S defaultState() {
        return null;
    }

    /** Increment when the plugin changes its preference schema incompatibly. */
    default int stateVersion() {
        return 1;
    }

    /**
     * Optional stable scope within the view, for example a document-specific UI profile.
     * Null shares presentation preferences across contexts. Must remain stable for the instance.
     */
    default String stateScope() {
        return null;
    }
}
