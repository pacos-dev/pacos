package org.pacos.base.component.tab.document;

import java.util.List;

/** Outcome of domain close and subsequent workspace reconciliation. */
public record CloseCommitResult(boolean committed, List<String> warnings) {

    public CloseCommitResult {
        warnings = List.copyOf(warnings);
    }

    public static CloseCommitResult rejected() {
        return new CloseCommitResult(false, List.of());
    }

    public static CloseCommitResult accepted(List<String> warnings) {
        return new CloseCommitResult(true, warnings);
    }
}
