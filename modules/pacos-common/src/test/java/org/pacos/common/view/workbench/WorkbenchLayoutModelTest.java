package org.pacos.common.view.workbench;

import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.pacos.base.component.workbench.WorkbenchDefinition;
import org.pacos.base.component.workbench.WorkbenchKey;
import org.pacos.base.component.workbench.WorkbenchSplitter;
import org.pacos.base.component.workbench.WorkbenchState;
import org.pacos.base.component.workbench.WorkbenchTopology;
import org.pacos.base.component.workbench.WorkbenchViewDefinition;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.pacos.base.component.workbench.WorkbenchPosition.LEFT_BOTTOM;
import static org.pacos.base.component.workbench.WorkbenchPosition.LEFT_TOP;
import static org.pacos.base.component.workbench.WorkbenchPosition.RIGHT_TOP;

class WorkbenchLayoutModelTest {

    private final WorkbenchDefinition definition = new WorkbenchDefinition(
            new WorkbenchKey("plugin", "main"), WorkbenchTopology.STANDARD, List.of(
                    new WorkbenchViewDefinition("explorer", LEFT_TOP, Set.of(LEFT_TOP), true),
                    new WorkbenchViewDefinition("history", LEFT_BOTTOM, Set.of(LEFT_BOTTOM, RIGHT_TOP), false),
                    new WorkbenchViewDefinition("variables", LEFT_BOTTOM, Set.of(LEFT_BOTTOM, RIGHT_TOP), false),
                    new WorkbenchViewDefinition("editor", RIGHT_TOP, Set.of(RIGHT_TOP), true)));
    private final WorkbenchLayoutModel model = new WorkbenchLayoutModel(definition);
    private final WorkbenchState defaults = model.reset();

    @Test
    void whenActivateThenReplaceViewInSameRegionOnly() {
        var state = model.activate(model.activate(defaults, "history"), "variables");

        assertEquals("variables", state.activeViews().get(LEFT_BOTTOM));
        assertEquals("editor", state.activeViews().get(RIGHT_TOP));
        assertSame(state, model.activate(state, "variables"));
    }

    @Test
    void whenCloseThenKeepPlacementAndOrder() {
        var state = model.close(defaults, "editor");

        assertFalse(state.activeViews().containsKey(RIGHT_TOP));
        assertEquals(defaults.positions(), state.positions());
        assertEquals(defaults.orders(), state.orders());
        assertSame(state, model.close(state, "editor"));
    }

    @Test
    void whenToggleThenChangeVisibilityBothWays() {
        var opened = model.toggle(defaults, "history");

        assertEquals("history", opened.activeViews().get(LEFT_BOTTOM));
        assertEquals(defaults, model.toggle(opened, "history"));
    }

    @Test
    void whenMoveWithinRegionThenUseFinalIndexInBothDirections() {
        var moved = model.move(defaults, "history", LEFT_BOTTOM, 1);

        assertEquals(1, moved.orders().get("history"));
        assertEquals(0, moved.orders().get("variables"));
        assertSame(moved, model.move(moved, "history", LEFT_BOTTOM, 1));
        assertEquals(defaults, model.move(moved, "history", LEFT_BOTTOM, 0));
    }

    @Test
    void whenViewHasNoPositionRestrictionThenAllowEveryTopologyPosition() {
        var unrestricted = new WorkbenchDefinition(new WorkbenchKey("plugin", "unrestricted"),
                WorkbenchTopology.STANDARD,
                List.of(new WorkbenchViewDefinition("view", LEFT_TOP, true)));
        var unrestrictedModel = new WorkbenchLayoutModel(unrestricted);

        assertEquals(RIGHT_TOP,
                unrestrictedModel.move(unrestrictedModel.reset(), "view", RIGHT_TOP, 0)
                        .positions().get("view"));
    }

    @Test
    void whenMoveActiveViewThenActivateAtDestination() {
        var active = model.activate(defaults, "history");
        var moved = model.move(active, "history", RIGHT_TOP, 1);

        assertFalse(moved.activeViews().containsKey(LEFT_BOTTOM));
        assertEquals("history", moved.activeViews().get(RIGHT_TOP));
        assertEquals(0, moved.orders().get("variables"));
        assertEquals(1, moved.orders().get("history"));
        assertEquals(RIGHT_TOP, moved.positions().get("history"));
    }

    @Test
    void whenMoveHiddenViewThenKeepDestinationSelection() {
        var moved = model.move(defaults, "history", RIGHT_TOP, 10);

        assertEquals("editor", moved.activeViews().get(RIGHT_TOP));
        assertEquals(1, moved.orders().get("history"));
    }

    @Test
    void whenMoveToForbiddenPositionThenRejectOperation() {
        assertThrows(IllegalArgumentException.class,
                () -> model.move(defaults, "explorer", RIGHT_TOP, 0));
    }

    @Test
    void whenMoveToNegativeIndexThenRejectOperation() {
        assertThrows(IllegalArgumentException.class,
                () -> model.move(defaults, "history", LEFT_BOTTOM, -1));
    }

    @Test
    void whenActivateUnknownViewThenRejectOperation() {
        assertThrows(IllegalArgumentException.class, () -> model.activate(defaults, "unknown"));
    }

    @Test
    void whenResizeThenChangeOnlySupportedSplitter() {
        var state = model.resize(defaults, WorkbenchSplitter.MAIN_HORIZONTAL, 45.0);

        assertEquals(45.0, state.splitters().get(WorkbenchSplitter.MAIN_HORIZONTAL));
        assertEquals(defaults.positions(), state.positions());
        assertEquals(defaults.activeViews(), state.activeViews());
        assertSame(state, model.resize(state, WorkbenchSplitter.MAIN_HORIZONTAL, 45.0));
    }

    @Test
    void whenResizeUnsupportedSplitterThenRejectOperation() {
        assertThrows(IllegalArgumentException.class,
                () -> model.resize(defaults, WorkbenchSplitter.BOTTOM_DOCK, 45.0));
    }

    @Test
    void whenRestoreWithoutSavedStateThenUseDefaults() {
        assertEquals(defaults, model.restore(null));
    }

    @Test
    void whenRestoreCurrentStateThenPreserveUserChoices() {
        var state = model.close(model.move(defaults, "history", RIGHT_TOP, 1), "explorer");

        assertEquals(state, model.restore(state));
    }

    @Test
    void whenRestoreRemovedAndNewViewsThenReconcileWithoutResettingValidPreferences() {
        var previous = new WorkbenchState(
                Map.of("explorer", LEFT_TOP, "old", LEFT_BOTTOM, "history", RIGHT_TOP),
                Map.of("explorer", 0, "old", 0, "history", 0),
                Map.of(LEFT_BOTTOM, "old", RIGHT_TOP, "history"),
                Map.of(WorkbenchSplitter.MAIN_HORIZONTAL, 42.0,
                        WorkbenchSplitter.BOTTOM_DOCK, 70.0));

        var restored = model.restore(previous);

        assertFalse(restored.positions().containsKey("old"));
        assertEquals(RIGHT_TOP, restored.positions().get("history"));
        assertEquals("history", restored.activeViews().get(RIGHT_TOP));
        assertFalse(restored.activeViews().containsKey(LEFT_TOP));
        assertEquals(42.0, restored.splitters().get(WorkbenchSplitter.MAIN_HORIZONTAL));
        assertFalse(restored.splitters().containsKey(WorkbenchSplitter.BOTTOM_DOCK));
        assertEquals(1, restored.orders().get("editor"));
    }

    @Test
    void whenRestoreForbiddenPlacementThenReturnViewToItsDefault() {
        var previous = new WorkbenchState(Map.of("explorer", RIGHT_TOP), Map.of("explorer", 0),
                Map.of(RIGHT_TOP, "explorer"), Map.of());

        var restored = model.restore(previous);

        assertEquals(LEFT_TOP, restored.positions().get("explorer"));
        assertEquals("explorer", restored.activeViews().get(LEFT_TOP));
        assertEquals("editor", restored.activeViews().get(RIGHT_TOP));
    }

    @Test
    void whenRestoreMovedActiveViewAndNewDefaultThenPrioritizePreviouslyActiveView() {
        var updated = new WorkbenchDefinition(new WorkbenchKey("plugin", "main"),
                WorkbenchTopology.STANDARD, List.of(
                        new WorkbenchViewDefinition("new", LEFT_TOP, Set.of(LEFT_TOP), true),
                        new WorkbenchViewDefinition("existing", LEFT_TOP, Set.of(LEFT_TOP), false)));
        var saved = new WorkbenchState(Map.of("existing", RIGHT_TOP), Map.of("existing", 0),
                Map.of(RIGHT_TOP, "existing"), Map.of());

        var restored = new WorkbenchLayoutModel(updated).restore(saved);

        assertEquals("existing", restored.activeViews().get(LEFT_TOP));
        assertEquals(LEFT_TOP, restored.positions().get("new"));
    }
}
