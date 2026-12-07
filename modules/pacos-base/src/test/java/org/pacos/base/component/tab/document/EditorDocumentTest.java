package org.pacos.base.component.tab.document;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

class EditorDocumentTest {

    private final EditorDocument<?> document = mock(EditorDocument.class, CALLS_REAL_METHODS);

    @Test
    void whenCanSaveEditableDocumentThenAllowSave() {
        doReturn(new DocumentState(0, false, false, false, false)).when(document).state();

        assertTrue(document.supportsSave());
        assertTrue(document.canSave());
    }

    @Test
    void whenCanSaveReadOnlyDocumentThenDenySave() {
        doReturn(new DocumentState(0, false, true, false, false)).when(document).state();

        assertFalse(document.canSave());
    }

    @Test
    void whenCanSaveUnsupportedDocumentThenDenyWithoutReadingState() {
        doReturn(false).when(document).supportsSave();

        assertFalse(document.canSave());
        verify(document, never()).state();
    }

    @Test
    void whenPreSaveDefaultThenAllowSave() {
        assertTrue(document.preSave().toCompletableFuture().join());
    }

    @Test
    void whenPostSaveDefaultThenCompleteWithoutAdditionalResult() {
        assertNull(document.postSave(null).toCompletableFuture().join());
    }
}
