package org.pacos.base.component.search;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

class SearchNavigationModeTest {

    @Test
    void whenNavigationModeResolvedThenPreserveSupportedModes() {
        assertArrayEquals(new SearchNavigationMode[]{SearchNavigationMode.ITEM, SearchNavigationMode.OCCURRENCE},
                SearchNavigationMode.values());
        assertEquals(SearchNavigationMode.ITEM, SearchNavigationMode.valueOf("ITEM"));
        assertEquals(SearchNavigationMode.OCCURRENCE, SearchNavigationMode.valueOf("OCCURRENCE"));
    }
}
