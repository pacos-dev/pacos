package org.pacos.base.component.search;

import java.util.concurrent.CompletionStage;
import java.util.function.BooleanSupplier;

/** Reveals a result using the owning view's selection and editor lifecycle.
 * Check isCurrent before every deferred UI mutation, including after opening a document.
 * A null occurrence denotes item-level navigation. Return false for rejected activation.
 */
public interface SearchTarget<T, K> {

    CompletionStage<Boolean> reveal(SearchMatch<T, K> match, FieldMatch occurrence,
                                    String query, BooleanSupplier isCurrent);

    /** Removes presentation state without closing or saving documents. */
    default void clear() {
    }
}
