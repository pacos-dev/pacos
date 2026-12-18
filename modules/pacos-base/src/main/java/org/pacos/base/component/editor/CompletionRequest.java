package org.pacos.base.component.editor;

import java.util.Objects;

/**
 * Immutable snapshot of an editor completion request.
 * Offsets use UTF-16 code units, consistent with Java strings and CodeMirror.
 *
 * @param document current editor document
 * @param cursorPosition cursor offset in the document, including the end position
 * @param explicit whether completion was explicitly requested by the user
 */
public record CompletionRequest(String document, int cursorPosition, boolean explicit) {
    public CompletionRequest {
        Objects.requireNonNull(document);
        if (cursorPosition < 0 || cursorPosition > document.length()) {
            throw new IllegalArgumentException("Invalid cursor position");
        }
    }
}
