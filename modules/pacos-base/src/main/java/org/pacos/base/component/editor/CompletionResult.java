package org.pacos.base.component.editor;

import java.util.List;

/**
 * Immutable completion response describing the text range to replace.
 * The range must contain the request cursor and remain within the original document.
 *
 * @param from inclusive UTF-16 start offset
 * @param to exclusive UTF-16 end offset
 * @param items completion candidates, defensively copied
 */
public record CompletionResult(int from, int to, List<CompleteBean> items) {
    public CompletionResult {
        if (from < 0 || to < from) {
            throw new IllegalArgumentException("Invalid completion range");
        }
        items = List.copyOf(items);
    }
}
