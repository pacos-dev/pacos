package org.pacos.core.component.variable.view.global;

import java.util.ArrayList;
import java.util.List;

import org.config.VaadinMock;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.pacos.core.component.variable.dto.SystemVariableDTO;
import org.pacos.core.component.variable.proxy.SystemVariableProxy;
import org.pacos.core.component.variable.system.global.GlobalVariableEvent;
import org.pacos.core.component.variable.system.global.GlobalVariableSystem;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SystemVariableGridTest {

    private SystemVariableDTO first;
    private SystemVariableDTO second;
    private GlobalVariableSystem system;
    private SystemVariableGrid grid;

    @BeforeEach
    void setUp() {
        VaadinMock.mockSystem();
        first = variable(1, "First");
        second = variable(2, "Second");
        var proxy = mock(SystemVariableProxy.class);
        when(proxy.loadVariables()).thenReturn(new ArrayList<>(List.of(first, second)));
        system = mock(GlobalVariableSystem.class);
        when(system.getSystemVariableProxy()).thenReturn(proxy);
        grid = new SystemVariableGrid(system);
    }

    @Test
    void whenModifiedIdsChangeThenRenderOnlyDirtyVariables() {
        grid.setModifiedVariables(List.of(1));

        assertTrue(grid.renderName(first).hasClassName("pacos-unsaved-label"));
        assertFalse(grid.renderName(second).hasClassName("pacos-unsaved-label"));
        assertEquals("First", grid.renderName(first).getText());

        grid.setModifiedVariables(List.of(2));

        assertFalse(grid.renderName(first).hasClassName("pacos-unsaved-label"));
        assertTrue(grid.renderName(second).hasClassName("pacos-unsaved-label"));
        grid.setModifiedVariables(List.of());
        assertFalse(grid.renderName(second).hasClassName("pacos-unsaved-label"));
    }

    @Test
    void whenSelectExistingVariableThenSelectMatchingRow() {
        grid.selectVariable(2);

        assertEquals(second, grid.asSingleSelect().getValue());
    }

    @Test
    void whenSelectUnknownVariableThenClearSelection() {
        grid.selectVariable(1);

        grid.selectVariable(99);

        assertTrue(grid.getSelectedItems().isEmpty());
    }

    @Test
    void whenGridDisposedThenUnsubscribeFromAllVariableEvents() {
        grid.dispose();

        verify(system).unsubscribe(eq(GlobalVariableEvent.REFRESH_ENTRY), any());
        verify(system).unsubscribe(eq(GlobalVariableEvent.ADD_NEW_VARIABLE_TO_GRID), any());
        verify(system).unsubscribe(eq(GlobalVariableEvent.REMOVED_ENTRY), any());
    }

    private SystemVariableDTO variable(int id, String name) {
        var variable = new SystemVariableDTO();
        variable.setId(id);
        variable.setName(name);
        return variable;
    }
}
