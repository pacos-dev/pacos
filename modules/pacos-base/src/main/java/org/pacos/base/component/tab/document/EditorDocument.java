package org.pacos.base.component.tab.document;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;

import com.vaadin.flow.component.Component;
import com.vaadin.flow.shared.Registration;

/** Plugin-owned document adapter. All methods are invoked under the owning UI lock. */
public interface EditorDocument<K> {

    K key();

    /** Returns the document-owned title component. It must not be shared with another tab. */
    Component title();

    /** Plain text for confirmation dialogs, tooltips and accessibility. */
    String displayName();

    DocumentState state();

    /** Returns the content, or null when the editor is hosted externally. */
    Component content();

    /** Requests focus when the user activates a tab header; programmatic selection retains the existing focus. */
    default void focusContent() {
    }

    /** Registers a state/title change listener. The caller owns its registration. */
    Registration addChangeListener(Runnable listener);

    /** Whether this document tracks modifications for the close-unmodified operation. */
    default boolean supportsModification() {
        return true;
    }

    /** Whether this document type exposes a save operation, regardless of current permissions. */
    default boolean supportsSave() {
        return true;
    }

    default boolean canSave() {
        return supportsSave() && !state().readOnly();
    }

    /** Checks access and prepares resources before a new tab is registered. */
    default CompletionStage<Boolean> preOpen() {
        return CompletableFuture.completedFuture(true);
    }

    /** Notifies the adapter after its tab has been registered. */
    default void postOpen() {
    }

    /** Whether the document may currently be closed by a user operation. */
    default boolean canClose() {
        return true;
    }

    /** Checks whether an interactive close may proceed after editor preparation. */
    default CompletionStage<Boolean> preClose() {
        return CompletableFuture.completedFuture(true);
    }

    /** Notifies the adapter after an interactive close has committed. */
    default void postClose() {
    }

    /** Captures pending browser/editor changes before an operation. */
    default CompletionStage<Boolean> prepare() {
        return CompletableFuture.completedFuture(true);
    }

    /** Validates and prepares the domain save after general editor preparation. */
    default CompletionStage<Boolean> preSave() {
        return CompletableFuture.completedFuture(true);
    }

    /** Synchronizes domain views after a committed save. Failure does not roll back persistence. */
    default CompletionStage<Void> postSave(SaveResult<K> result) {
        return CompletableFuture.completedFuture(null);
    }

    /** Persists the document and updates authoritative state on success. */
    CompletionStage<SaveResult<K>> save();

    /** Indicates whether the domain supports a separate Save as operation. */
    default boolean canSaveAs() {
        return false;
    }

    /** Opens the domain-owned destination workflow and completes on every dismissal path. */
    default CompletionStage<SaveResult<K>> saveAs() {
        return CompletableFuture.completedFuture(new SaveResult<>(SaveResult.Status.PERMISSION_DENIED, null, null));
    }

    /** Indicates whether the domain supports renaming this document. */
    default boolean canRename() {
        return false;
    }

    /** Opens the domain-owned rename workflow, preserving the editor identity. */
    default CompletionStage<SaveResult<K>> rename() {
        return CompletableFuture.completedFuture(new SaveResult<>(SaveResult.Status.PERMISSION_DENIED, null, null));
    }

    /** Releases document-owned resources when finally removed. */
    default void dispose() {
    }
}
