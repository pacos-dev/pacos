package org.pacos.base.component.tab;

import java.util.Objects;

/** Independent tab identity and plugin-owned restoration metadata. */
public record TabState<T>(String tabId, T data) {

    public TabState {
        if (tabId == null || tabId.isBlank() || tabId.length() > 255) {
            throw new IllegalArgumentException("Invalid tab identifier");
        }
        Objects.requireNonNull(data, "data");
    }
}
