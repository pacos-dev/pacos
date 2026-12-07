package org.pacos.base.component.tab.document;

/** Authoritative document state, independent of presentation. Revision changes on each edit. */
public record DocumentState(long revision, boolean dirty, boolean readOnly,
                            boolean conflict, boolean recoverable) {

    public DocumentState {
        if (revision < 0) {
            throw new IllegalArgumentException("Revision cannot be negative");
        }
    }

    /** Returns whether closing requires an explicit user decision. */
    public boolean requiresConfirmation() {
        return dirty || recoverable;
    }
}
