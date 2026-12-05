package org.pacos.common.view.search;

import java.io.Serializable;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.pacos.base.component.search.SearchMatch;

/** Immutable search-only visibility; an active empty result hides every row. */
public record SearchVisibility<K>(boolean filtered, Set<K> visibleKeys) implements Serializable {

    public SearchVisibility {
        visibleKeys = Set.copyOf(visibleKeys);
    }

    public static <K> SearchVisibility<K> unrestricted() {
        return new SearchVisibility<>(false, Set.of());
    }

    public static <T, K> SearchVisibility<K> matching(List<SearchMatch<T, K>> matches) {
        Set<K> visible = new HashSet<>();
        for (SearchMatch<T, K> match : matches) {
            visible.add(match.key());
            visible.addAll(match.ancestorKeys());
        }
        return new SearchVisibility<>(true, visible);
    }

    public boolean includes(K key) {
        return !filtered || visibleKeys.contains(key);
    }
}
