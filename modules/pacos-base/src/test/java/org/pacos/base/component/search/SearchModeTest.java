package org.pacos.base.component.search;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SearchModeTest {
    @Test
    void whenHighlightModeThenHighlightWithoutFiltering() {
        assertTrue(SearchMode.HIGHLIGHT.highlights());
        assertFalse(SearchMode.HIGHLIGHT.filters());
    }

    @Test
    void whenFilterModeThenFilterWithoutHighlighting() {
        assertFalse(SearchMode.FILTER.highlights());
        assertTrue(SearchMode.FILTER.filters());
    }

    @Test
    void whenCombinedModeThenFilterAndHighlight() {
        assertTrue(SearchMode.FILTER_AND_HIGHLIGHT.highlights());
        assertTrue(SearchMode.FILTER_AND_HIGHLIGHT.filters());
    }
}
