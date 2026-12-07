package org.pacos.base.component.search;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SearchGridOptionsTest {

    @Test
    void whenDefaultOptionsRequestedThenEnableGridNavigationWithoutContentCounts() {
        var options = SearchGridOptions.defaults();

        assertEquals(SearchMode.FILTER_AND_HIGHLIGHT, options.mode());
        assertTrue(options.selectResult());
        assertTrue(options.scrollToResult());
        assertTrue(options.expandAncestors());
        assertTrue(options.synchronizeSelection());
        assertFalse(options.showContentMatchCount());
    }

    @Test
    void whenModeIsMissingThenRejectOptions() {
        assertThrows(NullPointerException.class,
                () -> new SearchGridOptions(null, true, true, true, true, false));
    }
}
