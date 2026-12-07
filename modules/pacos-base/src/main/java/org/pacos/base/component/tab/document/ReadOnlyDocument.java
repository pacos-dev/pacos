package org.pacos.base.component.tab.document;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;

/** A viewer or navigation tab without document persistence. */
public interface ReadOnlyDocument<K> extends EditorDocument<K> {

    @Override
    default DocumentState state() {
        return new DocumentState(0, false, true, false, false);
    }

    @Override
    default boolean supportsSave() {
        return false;
    }

    @Override
    default boolean canSave() {
        return false;
    }

    @Override
    default CompletionStage<SaveResult<K>> save() {
        return CompletableFuture.completedFuture(new SaveResult<>(SaveResult.Status.SKIPPED, null, null));
    }
}
