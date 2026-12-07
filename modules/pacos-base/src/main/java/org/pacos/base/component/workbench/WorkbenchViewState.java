package org.pacos.base.component.workbench;

/**
 * Optional presentation preference contract implemented by a dockable component.
 * The plugin owns the state type and restoration logic. Only small, JSON-compatible
 * UI preferences belong here, never credentials, domain objects, documents or drafts.
 * Callbacks run synchronously under the owning UI lock. They must not recursively change
 * the workbench. The platform may checkpoint hidden or outgoing views before disposal;
 * keep required domain resources alive until the checkpoint completes.
 *
 * @param <S> plugin-defined JSON-compatible presentation preference type
 */
public interface WorkbenchViewState<S> {

    /**
     * Explicit type used to decode stored preferences without polymorphic class metadata.
     *
     * @return concrete preference DTO class
     */
    Class<S> stateType();

    /**
     * Captures the current preferences without mutating domain data.
     *
     * @return immutable preference snapshot, or null to skip saving
     */
    S captureState();

    /**
     * Applies previously captured preferences before first attachment or during explicit reset.
     * The plugin validates the payload and defers browser/data-dependent work as needed.
     *
     * @param state decoded preferences
     */
    void restoreState(S state);

    /**
     * Optional default preferences for an explicit reset. Null means the view
     * does not support live reset; the platform must not invent its defaults.
     *
     * @return plugin-defined default preferences, or null
     */
    default S defaultState() {
        return null;
    }

    /**
     * Increment when the plugin changes its preference schema incompatibly.
     *
     * @return positive schema version; incompatible snapshots are not restored
     */
    default int stateVersion() {
        return 1;
    }

    /**
     * Optional stable scope within the view, for example a document-specific UI profile.
     * Null shares presentation preferences across contexts. Must remain stable for the instance.
     * Prefer bounded, stable identifiers; do not generate a new scope per transient selection.
     *
     * @return context-specific preference identity, or null
     */
    default String stateScope() {
        return null;
    }
}
