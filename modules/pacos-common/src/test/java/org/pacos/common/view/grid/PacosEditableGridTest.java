package org.pacos.common.view.grid;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.pacos.common.view.grid.EditableGridColumnLayout.ColumnState;
import java.util.concurrent.atomic.AtomicInteger;

import com.vaadin.flow.data.renderer.ComponentRenderer;
import com.vaadin.flow.data.binder.Binder;
import com.vaadin.flow.component.html.Span;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;

class PacosEditableGridTest {

    @Test
    void whenLoadRowsThenDoNotEmitMutations() {
        PacosEditableGrid<Row, Integer> grid = grid();
        List<EditableGridEvent<Row, Integer>> events = new ArrayList<>();
        grid.addMutationListener(events::add);

        grid.loadRows(List.of(new Row(10, "loaded")));

        assertEquals(1, grid.rows().size());
        assertTrue(events.isEmpty());
    }

    @Test
    void whenAddRowThenEmitOneAddition() {
        PacosEditableGrid<Row, Integer> grid = grid();
        List<EditableGridEvent<Row, Integer>> events = new ArrayList<>();
        grid.addMutationListener(events::add);

        assertTrue(grid.addRow());

        assertEquals(1, grid.rows().size());
        assertEquals(1, events.size());
        assertEquals(EditableGridEvent.Kind.ADDED, events.getFirst().kind());
    }

    @Test
    void whenRemoveDeniedThenKeepRow() {
        PacosEditableGrid<Row, Integer> grid = grid();
        grid.loadRows(List.of(new Row(10, "protected")));
        grid.setMutationPolicies(() -> true, row -> true, row -> false);

        assertFalse(grid.removeRow(10));
        assertEquals(1, grid.rows().size());
    }

    @Test
    void whenRefreshAfterAdditionThenRetainSelection() {
        PacosEditableGrid<Row, Integer> grid = grid();
        Row selected = new Row(10, "selected");
        grid.loadRows(List.of(selected));
        grid.select(selected);

        grid.addRow();

        assertTrue(grid.getSelectedItems().contains(selected));
    }

    @Test
    void whenInstallFooterTwiceThenDoNotCreateDomainRows() {
        PacosEditableGrid<Row, Integer> grid = grid();
        grid.addColumn(Row::value);

        grid.installAddRowFooter();
        grid.installAddRowFooter();

        assertTrue(grid.rows().isEmpty());
    }

    @Test
    void whenRowsExceedCompactLimitThenEnableVirtualScrolling() {
        PacosEditableGrid<Row, Integer> grid = grid();
        grid.addColumn(Row::value);
        grid.installAddRowFooter();
        grid.setCompactRowLimit(1);

        grid.addRow();
        assertTrue(grid.isAllRowsVisible());
        assertTrue(grid.hasClassName("pacos-editable-grid-compact"));

        grid.addRow();
        assertFalse(grid.isAllRowsVisible());
        assertFalse(grid.hasClassName("pacos-editable-grid-compact"));

        grid.removeRow(2);
        assertTrue(grid.isAllRowsVisible());
    }

    @Test
    void whenAddDataColumnThenEnableSortingAndResizing() {
        var grid = grid();
        var column = grid.addColumn(Row::value);

        assertTrue(column.isSortable());
        assertTrue(column.isResizable());
    }

    @Test
    void whenAddActionColumnThenDoNotEnableSorting() {
        var grid = grid();
        var column = grid.addColumn(new ComponentRenderer<>(row -> new Span("Action")));

        assertFalse(column.isSortable());
    }

    @Test
    void whenAddRowThenPreserveDataProviderAndRegisteredOrder() {
        var grid = grid();
        var provider = grid.getDataProvider();
        grid.loadRows(List.of(new Row(10, "z"), new Row(11, "a")));

        grid.addRow();

        assertSame(provider, grid.getDataProvider());
        assertEquals(List.of(10, 11, 1), grid.rows().stream().map(Row::id).toList());
    }

    @Test
    void whenApplyLayoutThenRestorePreferencesWithoutEmittingMutationsOrLayoutEvents() {
        var grid = grid();
        grid.addColumn(Row::id).setKey("id");
        grid.addColumn(Row::value).setKey("value");
        List<EditableGridColumnLayout> layouts = new ArrayList<>();
        List<EditableGridEvent<Row, Integer>> mutations = new ArrayList<>();
        grid.addColumnLayoutChangeListener(layouts::add);
        grid.addMutationListener(mutations::add);
        var saved = new EditableGridColumnLayout(List.of(
                new ColumnState("value", true, "180px"), new ColumnState("id", false, "100px")));

        grid.applyColumnLayout(saved);

        assertEquals(saved, grid.getColumnLayout());
        assertTrue(layouts.isEmpty());
        assertTrue(mutations.isEmpty());
    }

    @Test
    void whenConfigureVisibilityThenProtectFooterAndActionColumns() {
        var grid = grid();
        var name = grid.addColumn(Row::value).setKey("name");
        var action = grid.addColumn(new ComponentRenderer<>(row -> new Span("Action"))).setKey("action");
        grid.installAddRowFooter(name);
        grid.enableColumnVisibilityConfiguration(action, Map.of("name", "Name"), Set.of());

        grid.applyColumnLayout(new EditableGridColumnLayout(List.of(
                new ColumnState("action", false, "10px"), new ColumnState("name", false, "180px"))));

        assertTrue(name.isVisible());
        assertTrue(action.isVisible());
        assertEquals(action, grid.getColumns().getLast());
    }

    @Test
    void whenApplyLayoutWithoutVisibilityMenuThenKeepFooterColumnVisible() {
        var grid = grid();
        var name = grid.addColumn(Row::value).setKey("name");
        grid.addColumn(Row::id).setKey("id");
        grid.installAddRowFooter(name);

        grid.applyColumnLayout(new EditableGridColumnLayout(List.of(
                new ColumnState("name", false, "180px"), new ColumnState("id", true, "100px"))));

        assertTrue(name.isVisible());
    }

    @Test
    void whenInvalidBinderRejectedThenAllowValidConfiguration() {
        var grid = grid();
        assertThrows(NullPointerException.class, () -> grid.configureBufferedEditor(null));

        var binder = new Binder<Row>();
        assertDoesNotThrow(() -> grid.configureBufferedEditor(binder));
        assertSame(binder, grid.getEditor().getBinder());
    }

    @Test
    void whenInvalidMutationPoliciesRejectedThenRetainPreviousPolicies() {
        var grid = grid();
        grid.setMutationPolicies(() -> true, row -> true, row -> true);

        assertThrows(NullPointerException.class,
                () -> grid.setMutationPolicies(() -> false, null, row -> false));

        assertTrue(grid.addRow());
        assertTrue(grid.removeRow(1));
    }

    private PacosEditableGrid<Row, Integer> grid() {
        AtomicInteger sequence = new AtomicInteger();
        return new PacosEditableGrid<>(Row::id, () -> new Row(sequence.incrementAndGet(), ""));
    }

    private record Row(int id, String value) {
    }
}
