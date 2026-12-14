package org.pacos.base.camunda;

import java.util.List;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SuppressWarnings("removal")
class LegacyAutomationCompatibilityTest {

    @Test
    void whenInspectLegacyAutomationTypesThenMarkEveryTypeForRemovalSince38() {
        for (Class<?> type : List.of(AutomationExecutionListener.class, AutomationExtensions.class,
                AutomationPluginListener.class, BlockCancellationResult.class, BlockExecutionContext.class,
                BlockFormHandler.class, BlockMetadata.class, ExecutableBlock.class, PacosBoundaryError.class,
                ProcessVariableManager.class, ResultVariable.class)) {
            var deprecated = type.getAnnotation(Deprecated.class);

            assertNotNull(deprecated, type.getName());
            assertEquals("3.8.0", deprecated.since());
            assertTrue(deprecated.forRemoval());
        }
    }
}
