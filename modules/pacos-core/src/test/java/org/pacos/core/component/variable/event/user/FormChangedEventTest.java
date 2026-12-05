package org.pacos.core.component.variable.event.user;

import org.junit.jupiter.api.Test;
import org.pacos.core.component.variable.view.user.UserVariableForm;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class FormChangedEventTest {

    @Test
    void whenFireEventThenRefreshDocumentState() {
        UserVariableForm formMock = mock(UserVariableForm.class);

        FormChangedEvent.fireEvent(true, formMock);

        verify(formMock).markAsChanged();
    }
}
