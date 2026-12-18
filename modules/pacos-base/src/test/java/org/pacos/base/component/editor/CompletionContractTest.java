package org.pacos.base.component.editor;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertNull;

class CompletionContractTest {
    @Test
    void whenCreateRequestWithInvalidCursorThenReject() {
        assertThrows(IllegalArgumentException.class, () -> new CompletionRequest("abc", 4, false));
    }

    @Test
    void whenCreateResultWithInvalidRangeThenReject() {
        assertThrows(IllegalArgumentException.class, () -> new CompletionResult(2, 1, List.of()));
    }

    @Test
    void whenModifyOriginalItemsThenResultRemainsUnchanged() {
        var item = new CompleteBean("label", "value", "text", "");
        var items = new ArrayList<>(List.of(item));
        var result = new CompletionResult(0, 1, items);
        items.clear();
        assertEquals(List.of(item), result.items());
    }
    @Test
    void whenValidateResultOutsideDocumentThenReject() {
        assertNull(NativeCodeMirror.validResult(new CompletionResult(0, 5, List.of()), 2, 4));
    }

    @Test
    void whenValidateResultOutsideCursorThenReject() {
        assertNull(NativeCodeMirror.validResult(new CompletionResult(0, 1, List.of()), 2, 4));
    }

    @Test
    void whenValidateResultWithTooManyItemsThenLimit() {
        var item = new CompleteBean("label", "value", "text", "");
        var result = new CompletionResult(0, 2, Collections.nCopies(101, item));
        assertEquals(100, NativeCodeMirror.validResult(result, 2, 4).items().size());
    }
}
