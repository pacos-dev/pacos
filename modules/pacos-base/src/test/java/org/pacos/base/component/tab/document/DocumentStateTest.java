package org.pacos.base.component.tab.document;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DocumentStateTest {

    @Test
    void whenRevisionNegativeThenRejectState() {
        assertThrows(IllegalArgumentException.class, () -> new DocumentState(-1, false, false, false, false));
    }

    @Test
    void whenDocumentCleanThenCloseWithoutConfirmation() {
        assertFalse(new DocumentState(0, false, false, false, false).requiresConfirmation());
    }

    @Test
    void whenDocumentDirtyThenRequireConfirmation() {
        assertTrue(new DocumentState(1, true, false, false, false).requiresConfirmation());
    }

    @Test
    void whenDocumentRecoverableThenRequireConfirmationEvenWithoutDirtyFlag() {
        assertTrue(new DocumentState(1, false, false, false, true).requiresConfirmation());
    }
}
