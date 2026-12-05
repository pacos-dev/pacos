package org.pacos.core.component.variable.view.user;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NewCollectionDialogTest {

    @Test
    void whenNameHasMinimumLengthThenAccept() {
        assertTrue(NewCollectionDialog.isValidName("abc"));
    }

    @Test
    void whenNameHasMaximumLengthThenAccept() {
        assertTrue(NewCollectionDialog.isValidName("a".repeat(255)));
    }

    @Test
    void whenNameIsTooShortOrBlankThenReject() {
        assertFalse(NewCollectionDialog.isValidName("  ab  "));
        assertFalse(NewCollectionDialog.isValidName("   "));
        assertFalse(NewCollectionDialog.isValidName(null));
    }

    @Test
    void whenNameExceedsMaximumLengthThenReject() {
        assertFalse(NewCollectionDialog.isValidName("a".repeat(256)));
    }
}
