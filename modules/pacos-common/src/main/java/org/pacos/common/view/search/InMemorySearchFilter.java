package org.pacos.common.view.search;

import java.util.Objects;
import java.util.function.Consumer;

import com.vaadin.flow.data.provider.InMemoryDataProvider;
import com.vaadin.flow.function.SerializableFunction;
import com.vaadin.flow.function.SerializablePredicate;

import org.pacos.base.component.search.SearchVisibility;

/** Owns only the search filter of a ListDataProvider or TreeDataProvider.
 * Never replaces a provider or removes a consumer's independently installed filter.
 * A consumer managing dynamic filters can instead supply its own visibility callback.
 */
public final class InMemorySearchFilter<T, K> implements Consumer<SearchVisibility<K>> {

    private final InMemoryDataProvider<T> provider;
    private final SerializableFunction<T, K> identity;
    private final FilterSlot<T> slot = new FilterSlot<>();
    private SerializablePredicate<T> baseline;
    private SerializablePredicate<T> installed;

    public InMemorySearchFilter(InMemoryDataProvider<T> provider, SerializableFunction<T, K> identity) {
        this.provider = Objects.requireNonNull(provider);
        this.identity = Objects.requireNonNull(identity);
    }

    @Override
    public void accept(SearchVisibility<K> visibility) {
        if (!visibility.filtered()) {
            clear();
            return;
        }
        SerializableFunction<T, K> key = identity;
        slot.predicate = item -> visibility.includes(key.apply(item));
        if (installed != null && provider.getFilter() == installed) {
            provider.refreshAll();
            return;
        }
        baseline = provider.getFilter();
        SerializablePredicate<T> existing = baseline;
        FilterSlot<T> searchSlot = slot;
        installed = existing == null ? searchSlot : item -> existing.test(item) && searchSlot.test(item);
        provider.setFilter(installed);
    }

    private void clear() {
        slot.predicate = null;
        if (installed != null) {
            if (provider.getFilter() == installed) {
                provider.setFilter(baseline);
            } else {
                provider.refreshAll();
            }
        }
        installed = null;
        baseline = null;
    }

    private static final class FilterSlot<T> implements SerializablePredicate<T> {
        private SerializablePredicate<T> predicate;

        @Override
        public boolean test(T item) {
            return predicate == null || predicate.test(item);
        }
    }
}
