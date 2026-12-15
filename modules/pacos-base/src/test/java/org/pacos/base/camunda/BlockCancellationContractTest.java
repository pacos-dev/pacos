package org.pacos.base.camunda;

import java.util.List;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;

// Exercise the legacy contract intentionally until its removal in PacOS 4.0.
@SuppressWarnings("java:S5738")
class BlockCancellationContractTest {

    @Test
    void whenContextualExecutionInvokedThenDelegateToLegacyBlock() throws Exception {
        var block = spy(new TestExecutableBlock());
        var variables = mock(ProcessVariableManager.class);
        var bean = new TestBean();
        var context = new BlockExecutionContext("process", "activity", "attempt");

        block.execute(variables, bean, List.of(), context);

        verify(block).execute(variables, bean, List.of());
    }

    @Test
    void whenLegacyBlockReceivesCancellationThenReportUnsupported() throws Exception {
        var block = new TestExecutableBlock();
        var context = new BlockExecutionContext("process", "activity", "attempt");

        assertEquals(BlockCancellationResult.UNSUPPORTED, block.cancel(context));
    }

    @Test
    void whenExecutionContextHasMissingIdentityThenReject() {
        assertThrows(IllegalArgumentException.class, () -> new BlockExecutionContext(null, "activity", "attempt"));
        assertThrows(IllegalArgumentException.class, () -> new BlockExecutionContext("process", "", "attempt"));
        assertThrows(IllegalArgumentException.class, () -> new BlockExecutionContext("process", "activity", " "));
    }

    @Test
    void whenContextualExecutionHasNullContextThenReject() {
        var block = new TestExecutableBlock();
        var variables = mock(ProcessVariableManager.class);
        var scopes = List.<org.vaadin.addons.variablefield.data.Scope>of();

        assertThrows(NullPointerException.class, () -> block.execute(variables, null, scopes, null));
    }
}
