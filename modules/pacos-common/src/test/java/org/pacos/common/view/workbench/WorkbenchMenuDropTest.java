package org.pacos.common.view.workbench;

import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.ComponentUtil;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.dnd.DragSource;
import com.vaadin.flow.component.dnd.DropEffect;
import com.vaadin.flow.component.dnd.DropEvent;
import com.vaadin.flow.component.dnd.DropTarget;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.Span;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.pacos.base.component.workbench.WorkbenchDefinition;
import org.pacos.base.component.workbench.WorkbenchKey;
import org.pacos.base.component.workbench.WorkbenchPosition;
import org.pacos.base.component.workbench.WorkbenchState;
import org.pacos.base.component.workbench.WorkbenchTopology;
import org.pacos.base.component.workbench.WorkbenchView;
import org.pacos.base.component.workbench.WorkbenchViewDefinition;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class WorkbenchMenuDropTest {

    private final List<WorkbenchMenu.Move> moves = new ArrayList<>();

    @Test
    void whenStandardRailHasEmptyGroupsThenAllRegionsHaveFullGapDropTargets() {
        var menu = menu(WorkbenchTopology.STANDARD);
        assertRailGaps(menu.leftRail(), "LEFT_TOP", "LEFT_BOTTOM");
        assertRailGaps(menu.rightRail(), "RIGHT_TOP", "RIGHT_BOTTOM");

        menu.clear();

        assertTrue(menu.leftRail().getChildren().findAny().isEmpty());
        assertTrue(menu.rightRail().getChildren().findAny().isEmpty());
    }

    @Test
    void whenExtendedRailHasEmptyGroupsThenBothGapsCoverAdjacentRegions() {
        var menu = menu(WorkbenchTopology.EXTENDED);

        assertRailGaps(menu.leftRail(), "LEFT_TOP", "LEFT_CENTER", "LEFT_CENTER", "LEFT_BOTTOM");
        assertRailGaps(menu.rightRail(), "RIGHT_TOP", "RIGHT_CENTER", "RIGHT_CENTER", "RIGHT_BOTTOM");
    }

    @Test
    void whenDropIntoEmptyRegionThenAppendAtIndexZero() {
        var menu = menu(WorkbenchTopology.STANDARD);
        fireDrop(gap(menu.leftRail(), "LEFT_BOTTOM"), button(menu));

        assertEquals(List.of(new WorkbenchMenu.Move("explorer", WorkbenchPosition.LEFT_BOTTOM, 0)), moves);
    }

    @Test
    void whenDropIntoForbiddenRegionOrForeignWorkbenchThenRejectMove() {
        var menu = menu(WorkbenchTopology.STANDARD);
        var other = menu(WorkbenchTopology.STANDARD);
        fireDrop(gap(menu.rightRail(), "RIGHT_BOTTOM"), button(menu));
        fireDrop(gap(menu.leftRail(), "LEFT_BOTTOM"), button(other));

        assertTrue(moves.isEmpty());
    }

    @Test
    void whenViewIsRegisteredThenExposeOnlyAllowedHighlightPositions() {
        var menu = menu(WorkbenchTopology.STANDARD);
        Button button = button(menu);

        assertTrue(button.hasClassName("pacos-workbench-allow-LEFT_TOP"));
        assertTrue(button.hasClassName("pacos-workbench-allow-LEFT_BOTTOM"));
        assertFalse(button.hasClassName("pacos-workbench-allow-RIGHT_BOTTOM"));
        assertEquals("LEFT_TOP", button.getElement().getAttribute("data-workbench-position"));
    }

    @Test
    void whenMoveAcrossRailsAndBackThenPreserveNativeDragSourceAndOtherButtons() {
        var topology = WorkbenchTopology.STANDARD;
        var definition = new WorkbenchDefinition(new WorkbenchKey("database", "cross-rail"), topology,
                List.of(new WorkbenchViewDefinition("explorer", WorkbenchPosition.LEFT_TOP,
                                topology.positions(), true),
                        new WorkbenchViewDefinition("editor", WorkbenchPosition.RIGHT_TOP,
                                topology.positions(), true)));
        Map<String, WorkbenchView<Void>> views = Map.of(
                "explorer", WorkbenchView.workspace("explorer", "Explorer", Span::new, Div::new),
                "editor", WorkbenchView.workspace("editor", "Editor", Span::new, Div::new));
        var model = new WorkbenchLayoutModel(definition);
        var initial = WorkbenchState.defaults(definition);
        var menu = new WorkbenchMenu(definition, views, initial, ignored -> {}, moves::add, () -> {});
        Button explorer = button(menu);
        Button editor = firstButton(menu.rightRail());
        Component editorParent = editor.getParent().orElseThrow();
        fireDrop(gap(menu.rightRail(), "RIGHT_BOTTOM"), explorer);
        var firstMove = moves.getLast();
        var moved = model.move(initial, firstMove.id(), firstMove.destination(), firstMove.index());
        menu.render(moved);

        assertEquals(WorkbenchPosition.RIGHT_BOTTOM, moved.positions().get("explorer"));
        assertTrue(menu.rightRail().getChildren().flatMap(Component::getChildren)
                .anyMatch(component -> component == explorer));
        assertSame(editorParent, editor.getParent().orElseThrow());
        assertTrue(DragSource.configure(explorer).isDraggable());
        assertTrue(DropTarget.configure(explorer).isActive());

        fireDrop(gap(menu.leftRail(), "LEFT_BOTTOM"), explorer);
        var secondMove = moves.getLast();
        menu.render(model.move(moved, secondMove.id(), secondMove.destination(), secondMove.index()));

        assertSame(explorer, firstButton(menu.leftRail()));
        assertSame(editorParent, editor.getParent().orElseThrow());
        assertEquals(List.of(
                new WorkbenchMenu.Move("explorer", WorkbenchPosition.RIGHT_BOTTOM, 0),
                new WorkbenchMenu.Move("explorer", WorkbenchPosition.LEFT_BOTTOM, 0)), moves);
    }

    @Test
    void whenDropHasNoSourceThenDoNotMoveView() {
        var menu = menu(WorkbenchTopology.STANDARD);

        fireDrop(gap(menu.leftRail(), "LEFT_BOTTOM"), null);

        assertTrue(moves.isEmpty());
    }

    @Test
    void whenBottomViewIsPresentThenNoDropSpacerFollowsItsButton() {
        var menu = menu(WorkbenchTopology.STANDARD);
        var explorer = button(menu);
        var model = new WorkbenchLayoutModel(new WorkbenchDefinition(
                new WorkbenchKey("database", "main"), WorkbenchTopology.STANDARD,
                List.of(new WorkbenchViewDefinition("explorer", WorkbenchPosition.LEFT_TOP,
                        Set.of(WorkbenchPosition.LEFT_TOP, WorkbenchPosition.LEFT_BOTTOM), true))));
        var initial = model.reset();

        menu.render(model.move(initial, "explorer", WorkbenchPosition.LEFT_BOTTOM, 0));

        assertEquals(List.of(explorer), explorer.getParent().orElseThrow().getChildren().toList());
        assertEquals("LEFT_BOTTOM", explorer.getElement().getAttribute("data-workbench-position"));
    }

    @Test
    void whenNativeDropTargetsOppositeRailButtonThenMoveBeforeItsView() {
        var topology = WorkbenchTopology.STANDARD;
        var definition = new WorkbenchDefinition(new WorkbenchKey("database", "cross-rail"), topology,
                List.of(new WorkbenchViewDefinition("explorer", WorkbenchPosition.LEFT_TOP,
                                topology.positions(), true),
                        new WorkbenchViewDefinition("editor", WorkbenchPosition.RIGHT_TOP,
                                topology.positions(), true)));
        Map<String, WorkbenchView<Void>> views = Map.of(
                "explorer", WorkbenchView.workspace("explorer", "Explorer", Span::new, Div::new),
                "editor", WorkbenchView.workspace("editor", "Editor", Span::new, Div::new));
        var menu = new WorkbenchMenu(definition, views, WorkbenchState.defaults(definition),
                ignored -> {}, moves::add, () -> {});

        fireDrop(firstButton(menu.rightRail()), button(menu));
        fireDrop(button(menu), firstButton(menu.rightRail()));

        assertEquals(List.of(
                new WorkbenchMenu.Move("explorer", WorkbenchPosition.RIGHT_TOP, 0),
                new WorkbenchMenu.Move("editor", WorkbenchPosition.LEFT_TOP, 0)), moves);
    }

    private static Component gap(Component rail, String position) {
        return rail.getChildren()
                .filter(component -> component.getElement().getClassList()
                        .contains("pacos-workbench-rail-spacer"))
                .filter(component -> position.equals(component.getElement().getAttribute("data-workbench-position")))
                .findFirst().orElseThrow();
    }

    private static void fireDrop(Component target, Component source) {
        DropEvent<?> event = mock(DropEvent.class);
        doReturn(target).when(event).getSource();
        when(event.getDragSourceComponent()).thenReturn(Optional.ofNullable(source));
        when(event.getDropEffect()).thenReturn(DropEffect.MOVE);
        ComponentUtil.fireEvent(target, event);
    }

    private WorkbenchMenu menu(WorkbenchTopology topology) {
        var definition = new WorkbenchDefinition(new WorkbenchKey("database", "main"), topology,
                List.of(new WorkbenchViewDefinition("explorer", WorkbenchPosition.LEFT_TOP,
                        Set.of(WorkbenchPosition.LEFT_TOP, WorkbenchPosition.LEFT_BOTTOM), true)));
        Map<String, WorkbenchView<Void>> views = Map.of("explorer",
                WorkbenchView.workspace("explorer", "Explorer", Span::new, Div::new));
        return new WorkbenchMenu(definition, views, WorkbenchState.defaults(definition),
                ignored -> {}, moves::add, () -> {});
    }

    private static Button button(WorkbenchMenu menu) {
        return firstButton(menu.leftRail());
    }

    private static Button firstButton(Component rail) {
        return rail.getChildren()
                .flatMap(Component::getChildren)
                .filter(Button.class::isInstance)
                .map(Button.class::cast)
                .findFirst().orElseThrow();
    }

    private static void assertRailGaps(Component rail, String... positions) {
        List<Component> gaps = rail.getChildren()
                .filter(component -> component.getElement().getClassList()
                        .contains("pacos-workbench-rail-spacer"))
                .toList();
        assertEquals(List.of(positions), gaps.stream()
                .map(component -> component.getElement().getAttribute("data-workbench-position")).toList());
        for (Component gap : gaps) {
            var target = DropTarget.configure(gap);
            assertTrue(target.isActive());
            assertEquals(DropEffect.MOVE, target.getDropEffect());
        }
    }
}
