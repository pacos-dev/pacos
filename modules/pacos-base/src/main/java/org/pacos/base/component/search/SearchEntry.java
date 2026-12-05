package org.pacos.base.component.search;

import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/** Searchable row with stable identity, independent of DTO equality and rendering. */
public record SearchEntry<T, K>(K key, T item, List<SearchField> fields) {

    public SearchEntry {
        Objects.requireNonNull(key, "key");
        Objects.requireNonNull(item, "item");
        fields = List.copyOf(fields);
        Set<String> keys = new HashSet<>();
        for (SearchField field : fields) {
            if (!keys.add(field.key())) {
                throw new IllegalArgumentException("Duplicate field key: " + field.key());
            }
        }
    }
}
