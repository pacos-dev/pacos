package org.pacos.base.component.search;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SearchScopeTest {

    @Test
    void whenScopeLimitsDepthThenIncludeBoundaryButDoNotTraverseIt() {
        var scope = new SearchScope<String>(3, node -> true, node -> true, false);

        assertTrue(scope.includes("table", 3));
        assertFalse(scope.traverses("table", 3));
        assertFalse(scope.includes("column", 4));
        assertFalse(scope.includeContent());
        assertFalse(scope.includes("root", -1));
        assertFalse(scope.traverses("root", -1));
    }

    @Test
    void whenScopeSkipsNodeThenDescendantsCanStillBeTraversed() {
        var scope = new SearchScope<String>(5, node -> !node.equals("folder"),
                node -> !node.equals("table"), true);

        assertFalse(scope.includes("folder", 1));
        assertTrue(scope.traverses("folder", 1));
        assertTrue(scope.includes("table", 2));
        assertFalse(scope.traverses("table", 2));
    }

    @Test
    void whenScopeIsUnlimitedThenIncludeAndTraverseRoot() {
        SearchScope<String> scope = SearchScope.all();

        assertTrue(scope.includes("root", 0));
        assertTrue(scope.traverses("root", 0));
        assertTrue(scope.includeContent());
    }

    @Test
    void whenScopeHasNegativeDepthThenRejectConfiguration() {
        assertThrows(IllegalArgumentException.class,
                () -> new SearchScope<String>(-1, node -> true, node -> true, true));
    }
}
