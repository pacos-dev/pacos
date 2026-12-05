package org.pacos.common.view.grid;

import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.pacos.common.view.grid.EditableGridColumnLayout.ColumnState;

import static org.junit.jupiter.api.Assertions.assertEquals;

class EditableGridColumnPolicyTest {

    @Test
    void whenSavedLayoutContainsUnknownAndDuplicateKeysThenNormalizeAgainstCurrentSchema() {
        var defaults = layout(state("name", true), state("value", true), state("extra", false), state("action", true));
        var saved = layout(state("removed", true), state("value", true), state("value", false), state("name", false));

        var result = EditableGridColumnPolicy.resolve(defaults, saved, Set.of("name"), "action");

        assertEquals(layout(state("value", true), state("name", true), state("extra", false), state("action", true)), result);
    }

    @Test
    void whenSavedLayoutMovesAndHidesActionThenKeepActionVisibleAndLast() {
        var defaults = layout(state("name", true), state("action", true));
        var saved = layout(new ColumnState("action", false, "10px"), new ColumnState("name", true, "180px"));

        var result = EditableGridColumnPolicy.resolve(defaults, saved, Set.of(), "action");

        assertEquals(layout(new ColumnState("name", true, "180px"), state("action", true)), result);
    }

    private EditableGridColumnLayout layout(ColumnState... states) {
        return new EditableGridColumnLayout(List.of(states));
    }

    private ColumnState state(String key, boolean visible) {
        return new ColumnState(key, visible, "100px");
    }
}
