package org.pacos.common.view.tab.document;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;

import com.vaadin.flow.component.Component;
import com.vaadin.flow.shared.Registration;

/** Plugin-owned document adapter. All methods are invoked under the owning UI lock. */
public interface EditorDocument<K> {

    K key();

    String title();

    DocumentState state();

    /** Returns the content, or null when the editor is hosted externally. */
    Component content();

    /** Registers a state/title change listener. The caller owns its registration. */
    Registration addChangeListener(Runnable listener);

    default boolean canSave() {
        return !state().readOnly();
    }

    /** Captures pending browser/editor changes before an operation. */
    default CompletionStage<Boolean> prepare() {
        return CompletableFuture.completedFuture(true);
    }

    /** Persists the document and updates authoritative state on success. */
    CompletionStage<SaveResult<K>> save();

    /** Releases document-owned resources when finally removed. */
    default void dispose() {
    }
}
