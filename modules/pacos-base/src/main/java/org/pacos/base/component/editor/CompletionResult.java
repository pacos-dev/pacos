package org.pacos.base.component.editor;

import java.util.List;

public record CompletionResult(int from, int to, List<CompleteBean> items) {
    public CompletionResult {
        if (from < 0 || to < from) {
            throw new IllegalArgumentException("Invalid completion range");
        }
        items = List.copyOf(items);
    }
}
