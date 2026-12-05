package org.pacos.common.view.grid;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.vaadin.flow.component.grid.Grid;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EditableGridColumnsTest {

    @Test
    void whenChangeVisibilityThenPublishOnlyActualChanges() {
        var grid = grid();
        var columns = new EditableGridColumns<>(grid);
        var events = new ArrayList<EditableGridColumnLayout>();
        var registration = columns.addListener(events::add);

        columns.changeVisibility("value", false);
        columns.changeVisibility("value", false);
        columns.changeVisibility("missing", true);

        assertFalse(grid.getColumnByKey("value").isVisible());
        assertEquals(1, events.size());
        assertEquals(columns.snapshot(), events.getFirst());
        registration.remove();
        columns.changeVisibility("value", true);
        assertEquals(1, events.size());
    }

    @Test
    void whenVisibilityConfigurationProtectsRequiredAndActionColumnsThenRejectHiding() {
        var grid = grid();
        var columns = new EditableGridColumns<>(grid);
        columns.configureVisibility(grid.getColumnByKey("action"), Map.of("name", "Name"), Set.of("name"));
        var events = new ArrayList<EditableGridColumnLayout>();
        columns.addListener(events::add);

        columns.changeVisibility("name", false);
        columns.changeVisibility("action", false);

        assertTrue(grid.getColumnByKey("name").isVisible());
        assertTrue(grid.getColumnByKey("action").isVisible());
        assertTrue(events.isEmpty());
    }

    @Test
    void whenVisibilityMenuReconfiguredThenApplyNewRequiredColumns() {
        var grid = grid();
        var columns = new EditableGridColumns<>(grid);
        var action = grid.getColumnByKey("action");
        columns.configureVisibility(action, Map.of(), Set.of("name"));
        columns.changeVisibility("value", false);

        columns.configureVisibility(action, Map.of(), Set.of("value"));

        assertTrue(grid.getColumnByKey("value").isVisible());
        columns.changeVisibility("name", false);
        assertFalse(grid.getColumnByKey("name").isVisible());
    }

    @Test
    void whenColumnHasNoKeyThenRejectSnapshot() {
        var grid = new Grid<String>();
        grid.addColumn(value -> value);
        var columns = new EditableGridColumns<>(grid);

        assertThrows(IllegalStateException.class, columns::snapshot);
    }

    @Test
    void whenActionColumnBelongsToAnotherGridThenRejectConfiguration() {
        var columns = new EditableGridColumns<>(grid());
        var foreign = grid().getColumnByKey("action");
        var labels = Map.<String, String>of();
        var required = Set.<String>of();

        assertThrows(IllegalArgumentException.class,
                () -> columns.configureVisibility(foreign, labels, required));
    }

    @Test
    void whenLayoutHasMissingWidthThenRetainCurrentWidth() {
        var grid = grid();
        grid.getColumnByKey("name").setWidth("125px");
        var columns = new EditableGridColumns<>(grid);
        var layout = new EditableGridColumnLayout(List.of(
                new EditableGridColumnLayout.ColumnState("name", true, null)));

        columns.apply(layout);

        assertEquals("125px", grid.getColumnByKey("name").getWidth());
    }

    private Grid<String> grid() {
        var grid = new Grid<String>();
        grid.addColumn(value -> value).setKey("name");
        grid.addColumn(value -> value).setKey("value");
        grid.addColumn(value -> value).setKey("action");
        return grid;
    }
}
