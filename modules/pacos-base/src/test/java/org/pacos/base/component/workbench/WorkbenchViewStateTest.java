package org.pacos.base.component.workbench;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;

class WorkbenchViewStateTest {

    @Test
    void whenOptionalMethodsNotOverriddenThenUseDefaultContract() {
        WorkbenchViewState<?> view = mock(WorkbenchViewState.class, CALLS_REAL_METHODS);

        assertNull(view.defaultState());
        assertEquals(1, view.stateVersion());
        assertNull(view.stateScope());
    }
}
