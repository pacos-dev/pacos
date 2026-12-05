package org.pacos.core.component.variable.event.user;

import org.pacos.core.component.variable.view.user.UserVariableForm;

public final class FormChangedEvent {
    private FormChangedEvent() {
    }

    @SuppressWarnings("java:S1172") // Retain the existing event signature for plugin compatibility.
    public static void fireEvent(Boolean changed, UserVariableForm userVariableForm) {
        userVariableForm.markAsChanged();
    }
}
