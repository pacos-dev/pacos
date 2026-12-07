package org.pacos.common.view.workbench;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.Span;
import org.junit.jupiter.api.Test;

import org.pacos.base.component.workbench.WorkbenchDefinition;
import org.pacos.base.component.workbench.WorkbenchKey;
import org.pacos.base.component.workbench.WorkbenchPosition;
import org.pacos.base.component.workbench.WorkbenchState;
import org.pacos.base.component.workbench.WorkbenchTopology;
import org.pacos.base.component.workbench.WorkbenchView;
import org.pacos.base.component.workbench.WorkbenchViewDefinition;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WorkbenchArrangeMenuTest {

    private final WorkbenchViewDefinition first = new WorkbenchViewDefinition("first",
            WorkbenchPosition.LEFT_TOP, Set.of(WorkbenchPosition.LEFT_TOP, WorkbenchPosition.RIGHT_TOP), true);
    private final WorkbenchViewDefinition second = new WorkbenchViewDefinition("second",
            WorkbenchPosition.LEFT_TOP, Set.of(WorkbenchPosition.LEFT_TOP), false);
    private final WorkbenchDefinition definition = new WorkbenchDefinition(new WorkbenchKey("database", "main"),
            WorkbenchTopology.STANDARD, List.of(first, second));
    private final WorkbenchState state = WorkbenchState.defaults(definition);
    private final List<WorkbenchMenu.Move> moves = new ArrayList<>();
    private final WorkbenchArrangeMenu menu = new WorkbenchArrangeMenu(definition,
            Map.of("first", WorkbenchView.workspace("first", "First", Span::new, Div::new),
                    "second", WorkbenchView.workspace("second", "Second", Span::new, Div::new)),
            () -> state, moves::add, () -> { });

    @Test
    void whenMoveRelativeThenUseFinalIndexAndIgnoreBoundaries() {
        menu.moveRelative("first", -1);
        menu.moveRelative("second", 1);

        assertTrue(moves.isEmpty());

        menu.moveRelative("first", 1);
        menu.moveRelative("second", -1);

        assertEquals(List.of(
                new WorkbenchMenu.Move("first", WorkbenchPosition.LEFT_TOP, 1),
                new WorkbenchMenu.Move("second", WorkbenchPosition.LEFT_TOP, 0)), moves);
    }

    @Test
    void whenMoveToPositionThenRespectAllowedPositionsAndIgnoreCurrentPosition() {
        menu.moveToPosition(first, WorkbenchPosition.LEFT_TOP);
        menu.moveToPosition(second, WorkbenchPosition.RIGHT_TOP);
        menu.moveToPosition(first, WorkbenchPosition.RIGHT_TOP);

        assertEquals(List.of(new WorkbenchMenu.Move("first", WorkbenchPosition.RIGHT_TOP, 0)), moves);
    }
}
