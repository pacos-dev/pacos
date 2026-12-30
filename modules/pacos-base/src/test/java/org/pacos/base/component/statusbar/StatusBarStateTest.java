package org.pacos.base.component.statusbar;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class StatusBarStateTest {
    @Test
    void whenLabelExceedsLimitThenTruncateWithEllipsis() {
        assertEquals("1234…", new StatusBarState("icon.svg", null, "123456", true).label());
    }

    @Test
    void whenLabelFitsLimitThenPreserveValue() {
        assertEquals("100%", new StatusBarState("icon.svg", null, "100%", true).label());
    }

    @Test
    void whenLabelIsBlankThenUseActivityDot() {
        assertNull(new StatusBarState("icon.svg", null, "  ", true).label());
    }

    @Test
    void whenLabelContainsLineBreakThenNormalizeToSingleLine() {
        assertEquals("A B", new StatusBarState("icon.svg", null, "A\nB", true).label());
    }
}
