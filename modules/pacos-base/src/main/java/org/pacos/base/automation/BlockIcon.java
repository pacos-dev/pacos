package org.pacos.base.automation;

import java.util.Objects;

/** Outline SVG path in a fixed 24 by 24 coordinate system. */
public record BlockIcon(String path) {
    public BlockIcon {
        Objects.requireNonNull(path);
        if (path.isBlank() || path.length() > 4096 || !path.matches("[MmZzLlHhVvCcSsQqTtAa0-9eE+.,\\s-]+")) {
            throw new IllegalArgumentException("Invalid SVG path");
        }
    }
}
