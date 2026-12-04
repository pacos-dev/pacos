package org.pacos.common.view.grid;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;

/** Ordered row storage using stable identities independent of mutable row values. */
final class EditableGridRows<T, K> {

    private final Function<T, K> identity;
    private final Map<K, T> rows = new LinkedHashMap<>();

    EditableGridRows(Function<T, K> identity) {
        this.identity = Objects.requireNonNull(identity, "identity");
    }

    List<T> snapshot() {
        return List.copyOf(rows.values());
    }

    K key(T row) {
        return Objects.requireNonNull(identity.apply(row), "row key");
    }

    void replace(List<T> values) {
        Map<K, T> replacement = new LinkedHashMap<>();
        for (T row : values) {
            if (replacement.putIfAbsent(key(row), row) != null) {
                throw new IllegalArgumentException("Duplicate row identity");
            }
        }
        rows.clear();
        rows.putAll(replacement);
    }

    void add(T row) {
        if (rows.putIfAbsent(key(row), row) != null) {
            throw new IllegalArgumentException("Duplicate row identity");
        }
    }

    /** Appends a complete batch or rejects it without modifying existing rows. */
    void append(List<T> values) {
        Map<K, T> next = new LinkedHashMap<>(rows);
        for (T value : values) {
            if (next.putIfAbsent(key(value), value) != null) {
                throw new IllegalArgumentException("Duplicate row identity");
            }
        }
        rows.clear();
        rows.putAll(next);
    }

    T remove(K key) {
        return rows.remove(key);
    }

    T find(K key) {
        return rows.get(key);
    }
}
