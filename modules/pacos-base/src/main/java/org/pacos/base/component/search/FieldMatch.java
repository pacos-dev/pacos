package org.pacos.base.component.search;

import java.util.Objects;

/** One occurrence in an indexed field; offsets are UTF-16, end exclusive.
 * Use -1 for both offsets when a backend cannot expose an exact range.
 */
public record FieldMatch(String fieldKey, String label, SearchField.Kind kind,
                         String revealKey, int start, int end) {

    public FieldMatch {
        Objects.requireNonNull(fieldKey, "fieldKey");
        Objects.requireNonNull(kind, "kind");
        if (!(start == -1 && end == -1) && (start < 0 || end <= start)) {
            throw new IllegalArgumentException("Invalid match range");
        }
    }
}
