package org.pacos.base.component.editor;

import java.util.Objects;

public record CompletionRequest(String document, int cursorPosition, boolean explicit) {
    public CompletionRequest {
        Objects.requireNonNull(document);
        if (cursorPosition < 0 || cursorPosition > document.length()) {
            throw new IllegalArgumentException("Invalid cursor position");
        }
    }
}
