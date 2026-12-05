package org.pacos.base.component.search;

import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/** All occurrences for a single row, in provider-defined navigation order.
 * Ancestor keys describe the root-to-parent path, excluding the matched row itself.
 */
public record SearchMatch<T, K>(K key, T item, List<FieldMatch> fields, List<K> ancestorKeys) {

    public SearchMatch(K key, T item, List<FieldMatch> fields) {
        this(key, item, fields, List.of());
    }

    public SearchMatch {
        Objects.requireNonNull(key, "key");
        Objects.requireNonNull(item, "item");
        fields = List.copyOf(fields);
        ancestorKeys = List.copyOf(ancestorKeys);
        if (fields.isEmpty()) {
            throw new IllegalArgumentException("A match requires at least one occurrence");
        }
        Set<K> path = new HashSet<>(ancestorKeys);
        if (path.size() != ancestorKeys.size() || path.contains(key)) {
            throw new IllegalArgumentException("Invalid ancestor path");
        }
    }

    public boolean hasRowMatch() {
        return fields.stream().anyMatch(field -> field.kind() == SearchField.Kind.ROW);
    }

    public long contentMatchCount() {
        return fields.stream().filter(field -> field.kind() == SearchField.Kind.CONTENT).count();
    }
}
