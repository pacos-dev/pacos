package org.pacos.common.view.param.event;

import java.util.Set;

import org.junit.jupiter.api.Test;
import org.pacos.common.view.clipboard.ClipboardActions;
import org.pacos.common.view.param.Param;
import org.pacos.common.view.param.ParamParser;

import static org.mockito.Mockito.mockStatic;

class PasteToClipboardSelectedParamTest {

    @Test
    void whenSelectedItemsEmptyThenNoReaction() {
        try (var clipboard = mockStatic(ClipboardActions.class)) {
            PasteToClipboardSelectedParam.fireEvent(Set.of());

            clipboard.verifyNoInteractions();
        }
    }

    @Test
    void whenSelectedItemsThenCopyLiteralParameters() {
        Set<Param> selected = Set.of(new Param("test", "test", true));
        String value = ParamParser.mapToString(selected.stream().toList());
        try (var clipboard = mockStatic(ClipboardActions.class)) {
            PasteToClipboardSelectedParam.fireEvent(selected);

            clipboard.verify(() -> ClipboardActions.copy(value, "Copied 1 variables to Clipboard"));
        }
    }
}
