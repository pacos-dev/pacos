package org.pacos.base.component.tab;

import java.util.List;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TabSheetStateTest {

    @Test
    void whenCreateStateWithDuplicateResourcesThenKeepIndependentTabs() {
        var first = new TabState<>("one", "/logs");
        var second = new TabState<>("two", "/logs");
        var state = new TabSheetState<>(List.of(first, second), "two");

        assertEquals(List.of(first, second), state.tabs());
        assertEquals("two", state.selectedTabId());
    }

    @Test
    void whenCreateStateWithDuplicateTabIdsThenReject() {
        var tabs = List.of(new TabState<>("one", "/a"), new TabState<>("one", "/b"));

        assertThrows(IllegalArgumentException.class, () -> new TabSheetState<>(tabs, "one"));
    }

    @Test
    void whenCreateStateWithMissingSelectionThenReject() {
        var tabs = List.of(new TabState<>("one", "/a"));

        assertThrows(IllegalArgumentException.class, () -> new TabSheetState<>(tabs, "other"));
    }

    @Test
    void whenCreateStateWithoutAccessOrderThenUseVisualOrder() {
        var tabs = List.of(new TabState<>("one", "/a"), new TabState<>("two", "/b"));

        var state = new TabSheetState<>(tabs, "one");

        assertEquals(List.of("one", "two"), state.accessOrder());
    }

    @Test
    void whenCreateStateWithDuplicateOrForeignAccessIdThenReject() {
        var tabs = List.of(new TabState<>("one", "/a"), new TabState<>("two", "/b"));
        var duplicate = List.of("one", "one");
        var foreign = List.of("one", "unknown");

        assertThrows(IllegalArgumentException.class, () -> new TabSheetState<>(tabs, "one", duplicate));
        assertThrows(IllegalArgumentException.class, () -> new TabSheetState<>(tabs, "one", foreign));
    }

    @Test
    void whenCreateEmptyStateThenAllowNullSelection() {
        assertTrue(new TabSheetState<>(List.of(), null).tabs().isEmpty());
    }

    @Test
    void whenCreateKeyWithBlankScopeThenReject() {
        assertThrows(IllegalArgumentException.class, () -> new TabSheetStateKey("plugin", "sheet", ""));
    }

    @Test
    void whenCreateTabWithBlankIdThenReject() {
        assertThrows(IllegalArgumentException.class, () -> new TabState<>(" ", "path"));
    }
}
