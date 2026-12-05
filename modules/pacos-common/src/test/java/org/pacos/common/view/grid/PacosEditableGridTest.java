package org.pacos.common.view.grid;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.pacos.common.view.grid.EditableGridColumnLayout.ColumnState;
import java.util.concurrent.atomic.AtomicInteger;

import com.vaadin.flow.component.grid.Grid;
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

    @Test
    void whenAddingForbiddenThenDoNotCreateOrPublishRow() {
        var grid = grid();
        var events = new ArrayList<EditableGridEvent<Row, Integer>>();
        grid.addMutationListener(events::add);
        grid.setMutationPolicies(() -> false, row -> true, row -> true);

        assertFalse(grid.addRow());
        assertTrue(grid.rows().isEmpty());
        assertTrue(events.isEmpty());
    }

    @Test
    void whenAppendRowsThenPublishAdditionForEachRowInOrder() {
        var grid = grid();
        var first = new Row(10, "first");
        var second = new Row(11, "second");
        var events = new ArrayList<EditableGridEvent<Row, Integer>>();
        grid.addMutationListener(events::add);

        assertTrue(grid.appendRows(List.of(first, second)));

        assertEquals(List.of(first, second), grid.rows());
        assertEquals(List.of(EditableGridEvent.Kind.ADDED, EditableGridEvent.Kind.ADDED),
                events.stream().map(EditableGridEvent::kind).toList());
        assertEquals(List.of(10, 11), events.stream().map(EditableGridEvent::key).toList());
    }

    @Test
    void whenAppendEmptyOrForbiddenThenPreserveRows() {
        var grid = grid();
        var existing = new Row(10, "existing");
        grid.loadRows(List.of(existing));
        assertFalse(grid.appendRows(List.of()));
        grid.setMutationPolicies(() -> false, row -> true, row -> true);

        assertFalse(grid.appendRows(List.of(new Row(11, "new"))));
        assertEquals(List.of(existing), grid.rows());
    }

    @Test
    void whenAppendContainsDuplicateIdentityThenRejectEntireBatch() {
        var grid = grid();
        var existing = new Row(10, "existing");
        grid.loadRows(List.of(existing));
        var incoming = List.of(new Row(11, "new"), new Row(10, "duplicate"));

        assertThrows(IllegalArgumentException.class, () -> grid.appendRows(incoming));

        assertEquals(List.of(existing), grid.rows());
    }

    @Test
    void whenEditingRegisteredRowThenPublishEditAndRejectStaleInstance() {
        var grid = grid();
        var row = new Row(10, "value");
        grid.loadRows(List.of(row));
        var events = new ArrayList<EditableGridEvent<Row, Integer>>();
        grid.addMutationListener(events::add);

        assertTrue(grid.isRowEditable(row));
        assertTrue(grid.rowEdited(row));
        var stale = new Row(10, "value");
        assertFalse(grid.isRowEditable(stale));
        assertFalse(grid.rowEdited(stale));

        assertEquals(1, events.size());
        assertEquals(EditableGridEvent.Kind.EDITED, events.getFirst().kind());
        assertSame(row, events.getFirst().row());
    }

    @Test
    void whenEditingForbiddenThenRejectMutation() {
        var grid = grid();
        var row = new Row(10, "value");
        grid.loadRows(List.of(row));
        grid.setMutationPolicies(() -> true, item -> false, item -> true);
        var events = new ArrayList<EditableGridEvent<Row, Integer>>();
        grid.addMutationListener(events::add);

        assertFalse(grid.isRowEditable(row));
        assertFalse(grid.rowEdited(row));
        assertTrue(events.isEmpty());
    }

    @Test
    void whenMutationListenerRemovedThenStopDeliveringEvents() {
        var grid = grid();
        var events = new ArrayList<EditableGridEvent<Row, Integer>>();
        var registration = grid.addMutationListener(events::add);
        grid.addRow();
        registration.remove();

        grid.removeRow(1);

        assertEquals(1, events.size());
        assertTrue(grid.rows().isEmpty());
    }

    @Test
    void whenDeleteSelectionContainsForbiddenRowThenKeepEntireSelection() {
        var grid = grid();
        grid.setSelectionMode(Grid.SelectionMode.MULTI);
        var first = new Row(10, "first");
        var second = new Row(11, "protected");
        grid.loadRows(List.of(first, second));
        grid.select(first);
        grid.select(second);
        grid.setMutationPolicies(() -> true, row -> true, row -> row.id() != 11);

        assertFalse(grid.deleteSelectedRows(true));
        assertEquals(List.of(first, second), grid.rows());
    }

    @Test
    void whenDeleteSelectedRowsThenPublishRemovalForEachSelectedRow() {
        var grid = grid();
        grid.setSelectionMode(Grid.SelectionMode.MULTI);
        var first = new Row(10, "first");
        var second = new Row(11, "second");
        var retained = new Row(12, "retained");
        grid.loadRows(List.of(first, second, retained));
        grid.select(first);
        grid.select(second);
        var events = new ArrayList<EditableGridEvent<Row, Integer>>();
        grid.addMutationListener(events::add);

        assertTrue(grid.deleteSelectedRows(true));

        assertEquals(List.of(retained), grid.rows());
        assertEquals(List.of(10, 11), events.stream().map(EditableGridEvent::key).toList());
        assertTrue(events.stream().allMatch(event -> event.kind() == EditableGridEvent.Kind.REMOVED));
    }

    @Test
    void whenDeleteShortcutWithoutGridFocusThenPreserveSelectedRow() {
        var grid = grid();
        var row = new Row(10, "selected");
        grid.loadRows(List.of(row));
        grid.select(row);

        assertFalse(grid.deleteSelectedRows(false));
        grid.getElement().setAttribute("data-pacos-grid-focus", "");
        assertTrue(grid.deleteSelectedRows(false));
        assertTrue(grid.rows().isEmpty());
    }

    @Test
    void whenNoSelectionThenDeleteReturnsFalse() {
        var grid = grid();
        grid.loadRows(List.of(new Row(10, "unselected")));

        assertFalse(grid.deleteSelectedRows(true));
        assertEquals(1, grid.rows().size());
    }

    @Test
    void whenClipboardUnavailableThenRejectCopyAndPaste() {
        var grid = grid();

        assertFalse(grid.copySelectedRows(true));
        assertFalse(grid.pasteRows(true).toCompletableFuture().join());
    }

    @Test
    void whenGridDetachedThenRejectClipboardEvenWithCodec() {
        var grid = grid();
        grid.setClipboardCodec(new GridClipboardCodec<Row>() {
            @Override
            public String encode(List<Row> rows) {
                return "encoded";
            }

            @Override
            public List<Row> decode(String text) {
                return List.of(new Row(10, text));
            }
        });

        assertFalse(grid.copySelectedRows(true));
        assertFalse(grid.pasteRows(true).toCompletableFuture().join());
    }

    @Test
    void whenFooterInstalledWithoutColumnsThenRejectConfiguration() {
        var grid = grid();

        assertThrows(IllegalStateException.class, grid::installAddRowFooter);
    }

    @Test
    void whenFooterColumnBelongsToAnotherGridThenRejectConfiguration() {
        var grid = grid();
        var foreign = grid().addColumn(Row::value);

        assertThrows(IllegalArgumentException.class, () -> grid.installAddRowFooter(foreign));
    }

    @Test
    void whenCompactLimitZeroThenKeepVirtualScrolling() {
        var grid = grid();
        grid.addColumn(Row::value);
        grid.installAddRowFooter();
        grid.setCompactRowLimit(0);

        assertFalse(grid.isAllRowsVisible());
        assertFalse(grid.hasClassName("pacos-editable-grid-compact"));
        assertThrows(IllegalArgumentException.class, () -> grid.setCompactRowLimit(-1));
    }

    @Test
    void whenConfigureBufferedEditorTwiceThenRejectSecondConfiguration() {
        var grid = grid();
        var first = new Binder<Row>();
        var second = new Binder<Row>();
        grid.configureBufferedEditor(first);

        assertThrows(IllegalStateException.class, () -> grid.configureBufferedEditor(second));
        assertSame(first, grid.getEditor().getBinder());
    }

    @Test
    void whenRemoveUnknownRowThenRejectWithoutMutation() {
        var grid = grid();
        grid.loadRows(List.of(new Row(10, "existing")));
        var events = new ArrayList<EditableGridEvent<Row, Integer>>();
        grid.addMutationListener(events::add);

        assertFalse(grid.removeRow(99));
        assertEquals(1, grid.rows().size());
        assertTrue(events.isEmpty());
    }

    @Test
    void whenFactoryReturnsNullThenRejectWithoutAddingRow() {
        var grid = new PacosEditableGrid<Row, Integer>(Row::id, () -> null);
        assertThrows(NullPointerException.class, grid::addRow);
        assertTrue(grid.rows().isEmpty());
    }

    @Test
    void whenAddPermissionRevokedDuringCommitCheckThenRejectAddition() {
        var grid = grid();
        var checks = new AtomicInteger();
        grid.setMutationPolicies(() -> checks.incrementAndGet() <= 2, row -> true, row -> true);

        assertFalse(grid.addRow());
        assertTrue(grid.rows().isEmpty());
    }

    @Test
    void whenRemovePermissionRevokedDuringCommitCheckThenKeepRow() {
        var grid = grid();
        var row = new Row(10, "existing");
        grid.loadRows(List.of(row));
        var checks = new AtomicInteger();
        grid.setMutationPolicies(() -> true, value -> true, value -> checks.incrementAndGet() == 1);

        assertFalse(grid.removeRow(10));
        assertEquals(List.of(row), grid.rows());
    }

    @Test
    void whenAppendPermissionRevokedDuringCommitCheckThenRejectBatch() {
        var grid = grid();
        var checks = new AtomicInteger();
        grid.setMutationPolicies(() -> checks.incrementAndGet() <= 2, row -> true, row -> true);

        assertFalse(grid.appendRows(List.of(new Row(10, "new"))));
        assertTrue(grid.rows().isEmpty());
    }

    @Test
    void whenClipboardConfigurationIsNullThenRejectConfiguration() {
        var grid = grid();
        assertThrows(NullPointerException.class, () -> grid.setClipboardCodec(null));
        assertThrows(NullPointerException.class, () -> grid.setPasteHandler(null));
    }

    private PacosEditableGrid<Row, Integer> grid() {
        AtomicInteger sequence = new AtomicInteger();
        return new PacosEditableGrid<>(Row::id, () -> new Row(sequence.incrementAndGet(), ""));
    }

    private record Row(int id, String value) {
    }
}
