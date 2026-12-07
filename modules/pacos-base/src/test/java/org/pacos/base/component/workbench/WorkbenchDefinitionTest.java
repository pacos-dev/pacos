package org.pacos.base.component.workbench;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WorkbenchDefinitionTest {

    private final WorkbenchKey key = new WorkbenchKey("database", "main");

    @Test
    void whenStandardTopologyThenProvideFourPositionsAndThreeSplitters() {
        assertEquals(4, WorkbenchTopology.STANDARD.positions().size());
        assertEquals(3, WorkbenchTopology.STANDARD.defaultSplitters().size());
        assertFalse(WorkbenchTopology.STANDARD.hasFixedCenter());
        assertFalse(WorkbenchTopology.STANDARD.positions().contains(WorkbenchPosition.LEFT_CENTER));
    }

    @Test
    void whenExtendedTopologyThenProvideSixPositionsAndFixedCenter() {
        assertEquals(6, WorkbenchTopology.EXTENDED.positions().size());
        assertEquals(6, WorkbenchTopology.EXTENDED.defaultSplitters().size());
        assertTrue(WorkbenchTopology.EXTENDED.hasFixedCenter());
        assertTrue(WorkbenchTopology.EXTENDED.positions().contains(WorkbenchPosition.RIGHT_CENTER));
    }

    @Test
    void whenDefineViewsThenPreserveIndependentDefaults() {
        var views = new ArrayList<>(List.of(view("explorer", WorkbenchPosition.LEFT_TOP, true)));
        var definition = new WorkbenchDefinition(key, WorkbenchTopology.STANDARD, views,
                Map.of(WorkbenchSplitter.MAIN_HORIZONTAL, 40.0));

        views.clear();

        assertEquals(1, definition.views().size());
        assertEquals(40.0, definition.splitterDefaults().get(WorkbenchSplitter.MAIN_HORIZONTAL));
        assertEquals(50.0, definition.splitterDefaults().get(WorkbenchSplitter.LEFT_VERTICAL));
        assertEquals(30.0, WorkbenchTopology.STANDARD.defaultSplitters().get(WorkbenchSplitter.MAIN_HORIZONTAL));
    }

    @Test
    void whenDefineDuplicateViewsThenRejectDefinition() {
        var views = List.of(view("explorer", WorkbenchPosition.LEFT_TOP, true),
                view("explorer", WorkbenchPosition.LEFT_BOTTOM, false));

        assertThrows(IllegalArgumentException.class,
                () -> new WorkbenchDefinition(key, WorkbenchTopology.STANDARD, views));
    }

    @Test
    void whenDefineUnsupportedPositionThenRejectDefinition() {
        var views = List.of(view("blocks", WorkbenchPosition.LEFT_CENTER, true));

        assertThrows(IllegalArgumentException.class,
                () -> new WorkbenchDefinition(key, WorkbenchTopology.STANDARD, views));
    }

    @Test
    void whenDefineTwoActiveViewsInSameRegionThenRejectDefinition() {
        var views = List.of(view("first", WorkbenchPosition.LEFT_TOP, true),
                view("second", WorkbenchPosition.LEFT_TOP, true));

        assertThrows(IllegalArgumentException.class,
                () -> new WorkbenchDefinition(key, WorkbenchTopology.STANDARD, views));
    }

    @Test
    void whenDefineUnsupportedSplitterThenRejectDefinition() {
        var splitters = Map.of(WorkbenchSplitter.BOTTOM_DOCK, 50.0);
        List<WorkbenchViewDefinition> views = List.of();

        assertThrows(IllegalArgumentException.class,
                () -> new WorkbenchDefinition(key, WorkbenchTopology.STANDARD, views, splitters));
    }

    @Test
    void whenDefineInvalidSplitterPositionsThenRejectDefinition() {
        List<WorkbenchViewDefinition> views = List.of();
        for (double value : List.of(0.0, 100.0, Double.NaN, Double.POSITIVE_INFINITY)) {
            var splitters = Map.of(WorkbenchSplitter.MAIN_HORIZONTAL, value);

            assertThrows(IllegalArgumentException.class,
                    () -> new WorkbenchDefinition(key, WorkbenchTopology.STANDARD, views, splitters));
        }
    }

    @Test
    void whenDefaultPositionIsNotAllowedThenRejectViewDefinition() {
        var allowed = Set.of(WorkbenchPosition.RIGHT_TOP);

        assertThrows(IllegalArgumentException.class,
                () -> new WorkbenchViewDefinition("editor", WorkbenchPosition.LEFT_TOP, allowed, true));
    }

    private WorkbenchViewDefinition view(String id, WorkbenchPosition position, boolean active) {
        return new WorkbenchViewDefinition(id, position, Set.of(position), active);
    }
}
