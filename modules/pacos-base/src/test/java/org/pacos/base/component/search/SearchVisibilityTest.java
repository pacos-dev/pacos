package org.pacos.base.component.search;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SearchVisibilityTest {

    @Test
    void whenUnrestrictedThenIncludeAllKeys() {
        var visibility = SearchVisibility.<Integer>unrestricted();

        assertTrue(visibility.includes(1));
        assertTrue(visibility.includes(2));
    }

    @Test
    void whenSearchHasNoMatchesThenExcludeAllKeys() {
        var visibility = SearchVisibility.<String, Integer>matching(List.of());

        assertFalse(visibility.includes(1));
    }

    @Test
    void whenMatchHasAncestorsThenIncludeMatchAndAncestorsOnly() {
        var field = new FieldMatch("name", "Name", SearchField.Kind.ROW, null, 0, 1);
        var visibility = SearchVisibility.matching(List.of(
                new SearchMatch<>(3, "match", List.of(field), List.of(1, 2))));

        assertTrue(visibility.includes(1));
        assertTrue(visibility.includes(2));
        assertTrue(visibility.includes(3));
        assertFalse(visibility.includes(4));
    }

    @Test
    void whenSourceSetChangesThenVisibilityRemainsUnchanged() {
        var keys = new HashSet<>(Set.of(1));
        var visibility = new SearchVisibility<>(true, keys);

        keys.clear();

        assertTrue(visibility.includes(1));
    }
}
