package org.pacos.core.component.variable.event.user;

import java.util.Set;

import org.junit.jupiter.api.Test;
import org.pacos.common.view.clipboard.ClipboardActions;
import org.pacos.core.component.variable.dto.UserVariableDTO;

import static org.mockito.Mockito.mockStatic;

class PasteToClipboardSelectedVariablesTest {

    @Test
    void whenVariablesAreEmptyThenDoNotModifyClipboard() {
        try (var clipboard = mockStatic(ClipboardActions.class)) {
            PasteToClipboardSelectedVariables.fireEvent(Set.of());

            clipboard.verifyNoInteractions();
        }
    }

    @Test
    void whenVariablesAreSetThenModifyClipboard() {
        UserVariableDTO dto = new UserVariableDTO();
        dto.setName("test");
        dto.setInitialValue("test");

        try (var clipboard = mockStatic(ClipboardActions.class)) {
            PasteToClipboardSelectedVariables.fireEvent(Set.of(dto));

            clipboard.verify(() -> ClipboardActions.copy("\"test\":\"test\"", "Copied 1 variables to Clipboard"));
        }
    }
}
