package org.pacos.common.view.grid;

import java.util.List;
import java.util.Objects;

/** Column presentation preferences in display order. */
public record EditableGridColumnLayout(List<ColumnState> columns) {

    public EditableGridColumnLayout {
        columns = List.copyOf(columns);
    }

    public record ColumnState(String key, boolean visible, String width) {

        public ColumnState {
            Objects.requireNonNull(key, "key");
            if (key.isBlank()) {
                throw new IllegalArgumentException("Column key must not be blank");
            }
        }
    }
}
