package org.pacos.common.view.workbench;

import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.icon.SvgIcon;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.pacos.base.component.workbench.WorkbenchDefinition;
import org.pacos.base.component.workbench.WorkbenchKey;
import org.pacos.base.component.workbench.WorkbenchPosition;
import org.pacos.base.component.workbench.WorkbenchState;
import org.pacos.base.component.workbench.WorkbenchTopology;
import org.pacos.base.component.workbench.WorkbenchViewDefinition;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WorkbenchViewMenuTest {

    private final WorkbenchViewDefinition first = new WorkbenchViewDefinition("first",
            WorkbenchPosition.LEFT_TOP, Set.of(WorkbenchPosition.LEFT_TOP, WorkbenchPosition.RIGHT_TOP), true);
    private final WorkbenchViewDefinition second = new WorkbenchViewDefinition("second",
            WorkbenchPosition.LEFT_TOP, Set.of(WorkbenchPosition.LEFT_TOP), false);
    private final WorkbenchDefinition definition = new WorkbenchDefinition(new WorkbenchKey("database", "main"),
            WorkbenchTopology.STANDARD, List.of(first, second));
    private WorkbenchState state = WorkbenchState.defaults(definition);
    private final List<WorkbenchMenu.Move> moves = new ArrayList<>();
    private final WorkbenchViewMenu firstMenu = createMenu(first);
    private final WorkbenchViewMenu secondMenu = createMenu(second);

    @Test
    void whenMoveRelativeThenUseFinalIndexAndIgnoreBoundaries() {
        firstMenu.moveRelative(-1);
        secondMenu.moveRelative(1);

        assertTrue(moves.isEmpty());

        firstMenu.moveRelative(1);
        secondMenu.moveRelative(-1);

        assertEquals(List.of(
                new WorkbenchMenu.Move("first", WorkbenchPosition.LEFT_TOP, 1),
                new WorkbenchMenu.Move("second", WorkbenchPosition.LEFT_TOP, 0)), moves);
    }

    @Test
    void whenMoveToPositionThenMoveOnlyOwningViewToAllowedDestination() {
        firstMenu.moveToPosition(WorkbenchPosition.LEFT_TOP);
        secondMenu.moveToPosition(WorkbenchPosition.RIGHT_TOP);
        firstMenu.moveToPosition(WorkbenchPosition.RIGHT_TOP);

        assertEquals(List.of(new WorkbenchMenu.Move("first", WorkbenchPosition.RIGHT_TOP, 0)), moves);
    }

    @Test
    void whenLayoutChangesThenUseCurrentPositionAndOrder() {
        var model = new WorkbenchLayoutModel(definition);
        state = model.move(state, "first", WorkbenchPosition.RIGHT_TOP, 0);

        firstMenu.moveToPosition(WorkbenchPosition.RIGHT_TOP);
        firstMenu.moveToPosition(WorkbenchPosition.LEFT_TOP);

        assertEquals(List.of(new WorkbenchMenu.Move("first", WorkbenchPosition.LEFT_TOP, 1)), moves);
    }

    @Test
    void whenMenuClearedThenIgnoreFurtherCommands() {
        firstMenu.clear();
        firstMenu.clear();

        firstMenu.moveRelative(1);
        firstMenu.moveToPosition(WorkbenchPosition.RIGHT_TOP);

        assertTrue(moves.isEmpty());
    }

    private WorkbenchViewMenu createMenu(WorkbenchViewDefinition view) {
        var positions = view.allowedPositions().isEmpty()
                ? WorkbenchTopology.STANDARD.positions() : view.allowedPositions();
        return new WorkbenchViewMenu(new Button(view.id()), view, positions,
                () -> state, moves::add, () -> {});
    }

    @Test
    void whenDestinationLabelCreatedThenUseMatchingDockIconAndText() {
        for (WorkbenchPosition position : WorkbenchPosition.values()) {
            Span label = WorkbenchViewMenu.destinationLabel(position);
            var children = label.getChildren().toList();
            var icon = assertInstanceOf(SvgIcon.class, children.getFirst());
            String resource = "icons/dock-" + position.name().toLowerCase(Locale.ROOT).replace('_', '-') + ".svg";

            assertEquals(resource, icon.getSrc());
            assertNotNull(getClass().getResource("/META-INF/resources/" + resource));
            assertEquals("true", icon.getElement().getAttribute("aria-hidden"));
            assertEquals(2, children.size());
            assertInstanceOf(Span.class, children.get(1));
            assertTrue(label.hasClassName("menuitem"));
        }
    }
}
