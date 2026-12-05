package org.pacos.base.component.search;

import java.util.Objects;

/** Explicitly authorized searchable text. Never supply credentials or secret values. */
public record SearchField(String key, String label, String value, Kind kind, String revealKey) {

    public enum Kind {
        ROW, CONTENT
    }

    public SearchField {
        Objects.requireNonNull(key, "key");
        Objects.requireNonNull(kind, "kind");
        if (key.isBlank()) {
            throw new IllegalArgumentException("Field key must not be blank");
        }
    }
}
