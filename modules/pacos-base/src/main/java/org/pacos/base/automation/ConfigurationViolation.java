package org.pacos.base.automation;

import java.util.Objects;

/** A configuration diagnostic independent of the editor and execution runtime. */
public record ConfigurationViolation(String field, String message, Severity severity) {

    public enum Severity {
        ERROR,
        WARNING
    }

    public ConfigurationViolation {
        Objects.requireNonNull(field);
        Objects.requireNonNull(message);
        Objects.requireNonNull(severity);
    }

    public static ConfigurationViolation error(String field, String message) {
        return new ConfigurationViolation(field, message, Severity.ERROR);
    }
}
