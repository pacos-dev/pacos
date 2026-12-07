package org.pacos.base.component.workbench;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

class WorkbenchStateTest {

    @Test
    void whenCreateDefaultsThenAssignOrdersWithinEachRegion() {
        var definition = new WorkbenchDefinition(new WorkbenchKey("apinity", "main"),
                WorkbenchTopology.STANDARD, List.of(
                        view("explorer", WorkbenchPosition.LEFT_TOP, true),
                        view("variables", WorkbenchPosition.LEFT_BOTTOM, false),
                        view("history", WorkbenchPosition.LEFT_BOTTOM, false),
                        view("request", WorkbenchPosition.RIGHT_TOP, true)));

        var state = WorkbenchState.defaults(definition);

        assertEquals(Map.of("explorer", 0, "variables", 0, "history", 1, "request", 0), state.orders());
        assertEquals(Map.of(WorkbenchPosition.LEFT_TOP, "explorer", WorkbenchPosition.RIGHT_TOP, "request"),
                state.activeViews());
        assertFalse(state.activeViews().containsKey(WorkbenchPosition.LEFT_BOTTOM));
        assertEquals(definition.splitterDefaults(), state.splitters());
    }

    @Test
    void whenStateCreatedThenCopyAllPreferences() {
        var positions = new HashMap<>(Map.of("editor", WorkbenchPosition.RIGHT_TOP));
        var orders = new HashMap<>(Map.of("editor", 0));
        var active = new EnumMap<>(Map.of(WorkbenchPosition.RIGHT_TOP, "editor"));
        var splitters = new EnumMap<>(Map.of(WorkbenchSplitter.MAIN_HORIZONTAL, 40.0));
        var state = new WorkbenchState(positions, orders, active, splitters);

        positions.clear();
        orders.clear();
        active.clear();
        splitters.clear();

        assertEquals(Map.of("editor", WorkbenchPosition.RIGHT_TOP), state.positions());
        assertEquals(Map.of("editor", 0), state.orders());
        assertEquals(Map.of(WorkbenchPosition.RIGHT_TOP, "editor"), state.activeViews());
        assertEquals(Map.of(WorkbenchSplitter.MAIN_HORIZONTAL, 40.0), state.splitters());
        var immutablePositions = state.positions();
        assertThrows(UnsupportedOperationException.class, immutablePositions::clear);
    }

    @Test
    void whenViewHasNoOrderThenRejectState() {
        var positions = Map.of("editor", WorkbenchPosition.RIGHT_TOP);
        Map<String, Integer> orders = Map.of();

        Map<WorkbenchPosition, String> active = Map.of();
        Map<WorkbenchSplitter, Double> splitters = Map.of();
        assertThrows(IllegalArgumentException.class,
                () -> new WorkbenchState(positions, orders, active, splitters));
    }

    @Test
    void whenOrdersConflictWithinRegionThenRejectState() {
        var positions = Map.of("first", WorkbenchPosition.RIGHT_TOP, "second", WorkbenchPosition.RIGHT_TOP);
        var orders = Map.of("first", 0, "second", 0);

        Map<WorkbenchPosition, String> active = Map.of();
        Map<WorkbenchSplitter, Double> splitters = Map.of();
        assertThrows(IllegalArgumentException.class,
                () -> new WorkbenchState(positions, orders, active, splitters));
    }

    @Test
    void whenOrderIsNegativeThenRejectState() {
        var positions = Map.of("first", WorkbenchPosition.RIGHT_TOP);
        var orders = Map.of("first", -1);

        Map<WorkbenchPosition, String> active = Map.of();
        Map<WorkbenchSplitter, Double> splitters = Map.of();
        assertThrows(IllegalArgumentException.class,
                () -> new WorkbenchState(positions, orders, active, splitters));
    }

    @Test
    void whenActiveViewIsInAnotherRegionThenRejectState() {
        var positions = Map.of("editor", WorkbenchPosition.RIGHT_TOP);
        var orders = Map.of("editor", 0);
        var active = Map.of(WorkbenchPosition.LEFT_TOP, "editor");

        Map<WorkbenchSplitter, Double> splitters = Map.of();
        assertThrows(IllegalArgumentException.class,
                () -> new WorkbenchState(positions, orders, active, splitters));
    }

    @Test
    void whenActiveViewIsUnknownThenRejectState() {
        var active = Map.of(WorkbenchPosition.RIGHT_TOP, "editor");

        Map<String, WorkbenchPosition> positions = Map.of();
        Map<String, Integer> orders = Map.of();
        Map<WorkbenchSplitter, Double> splitters = Map.of();
        assertThrows(IllegalArgumentException.class,
                () -> new WorkbenchState(positions, orders, active, splitters));
    }

    @Test
    void whenSplitterIsCollapsedThenRejectState() {
        var splitters = Map.of(WorkbenchSplitter.MAIN_HORIZONTAL, 100.0);

        Map<String, WorkbenchPosition> positions = Map.of();
        Map<String, Integer> orders = Map.of();
        Map<WorkbenchPosition, String> active = Map.of();
        assertThrows(IllegalArgumentException.class,
                () -> new WorkbenchState(positions, orders, active, splitters));
    }

    private WorkbenchViewDefinition view(String id, WorkbenchPosition position, boolean active) {
        return new WorkbenchViewDefinition(id, position, Set.of(position), active);
    }
}
