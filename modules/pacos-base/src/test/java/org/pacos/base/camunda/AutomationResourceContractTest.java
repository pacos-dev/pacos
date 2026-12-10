package org.pacos.base.camunda;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.verifyNoInteractions;

class AutomationResourceContractTest {

    @Test
    void whenLegacyListenerReceivesRollbackThenDoNotTerminateExecution() {
        AutomationExecutionListener delegate = mock(AutomationExecutionListener.class);
        AutomationExecutionListener listener = delegate::executionTerminated;

        assertDoesNotThrow(() -> listener.resourceRolledBack("process", "type", "resource"));
        verifyNoInteractions(delegate);
    }

    @Test
    void whenManagerCannotGuaranteeCompensationThenRejectResourceRegistration() {
        ProcessVariableManager manager = mock(ProcessVariableManager.class, CALLS_REAL_METHODS);

        assertThrows(UnsupportedOperationException.class,
                () -> manager.registerRollbackResource("type", "resource"));
    }
}
