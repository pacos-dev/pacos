package org.pacos.base.component.search;

import java.util.List;
import java.util.concurrent.CompletionStage;

/** Supplies ordered, unique row matches from authorized data only.
 * Providers must enforce search scope before expensive traversal where possible.
 * A completion can occur on any thread.
 */
@FunctionalInterface
public interface SearchProvider<T, K> {

    CompletionStage<List<SearchMatch<T, K>>> search(String query, SearchScope<T> scope);
}
