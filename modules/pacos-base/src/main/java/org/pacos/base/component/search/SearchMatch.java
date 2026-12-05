package org.pacos.base.component.search;

import java.util.List;
import java.util.Objects;

/** All occurrences for a single row, in provider-defined navigation order. */
public record SearchMatch<T, K>(K key, T item, List<FieldMatch> fields) {

    public SearchMatch {
        Objects.requireNonNull(key, "key");
        Objects.requireNonNull(item, "item");
        fields = List.copyOf(fields);
        if (fields.isEmpty()) {
            throw new IllegalArgumentException("A match requires at least one occurrence");
        }
    }

    public boolean hasRowMatch() {
        return fields.stream().anyMatch(field -> field.kind() == SearchField.Kind.ROW);
    }

    public long contentMatchCount() {
        return fields.stream().filter(field -> field.kind() == SearchField.Kind.CONTENT).count();
    }
}
