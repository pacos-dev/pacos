package org.pacos.base.component.tab;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EditorTabLimitTest {

    @Test
    void whenValidateLimitThenAcceptOnlyConfiguredRange() {
        assertTrue(EditorTabLimit.isValid(1));
        assertTrue(EditorTabLimit.isValid(100));
        assertFalse(EditorTabLimit.isValid(0));
        assertFalse(EditorTabLimit.isValid(101));
    }

    @Test
    void whenNormalizeInvalidLimitThenUseDefault() {
        assertEquals(25, EditorTabLimit.normalize(0));
        assertEquals(25, EditorTabLimit.normalize(101));
        assertEquals(42, EditorTabLimit.normalize(42));
    }
}
