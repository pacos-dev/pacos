package org.pacos.base.component.tab.document;

import java.util.Objects;

/** Terminal outcome of a domain save operation. */
public record SaveResult<K>(Status status, String message, K replacementKey) {

    public enum Status {
        SAVED, CANCELLED, VALIDATION_FAILED, PERMISSION_DENIED, CONFLICT,
        FAILED, COMMITTED_WITH_WARNING, SKIPPED
    }

    public SaveResult {
        Objects.requireNonNull(status, "status");
        if (replacementKey != null && !committed(status)) {
            throw new IllegalArgumentException("Only a committed save can replace document identity");
        }
    }

    public static <K> SaveResult<K> saved() {
        return new SaveResult<>(Status.SAVED, null, null);
    }

    public static <K> SaveResult<K> failed(String message) {
        return new SaveResult<>(Status.FAILED, message, null);
    }

    public boolean permitsClose() {
        return status == Status.SAVED || status == Status.SKIPPED;
    }

    public boolean committed() {
        return committed(status);
    }

    private static boolean committed(Status status) {
        return status == Status.SAVED || status == Status.COMMITTED_WITH_WARNING;
    }
}
