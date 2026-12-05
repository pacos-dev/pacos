package org.pacos.core.component.repository.service;

/** A repository validation failure associated with a specific input field. */
public class RepositoryFieldException extends IllegalArgumentException {

    public enum Field {
        NAME, URL
    }

    private final Field field;

    public RepositoryFieldException(Field field, String message) {
        super(message);
        this.field = field;
    }

    public RepositoryFieldException(Field field, String message, Throwable cause) {
        super(message, cause);
        this.field = field;
    }

    public Field getField() {
        return field;
    }
}
