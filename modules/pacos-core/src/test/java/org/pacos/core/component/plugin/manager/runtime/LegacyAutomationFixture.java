package org.pacos.core.component.plugin.manager.runtime;

import org.pacos.base.camunda.AutomationExecutionListener;
import org.pacos.base.camunda.AutomationPluginListener;
import org.pacos.base.camunda.ExecutableBlock;
import org.springframework.context.support.GenericApplicationContext;

import static org.mockito.Mockito.mock;

@SuppressWarnings("removal")
final class LegacyAutomationFixture {

    private LegacyAutomationFixture() {
    }

    static void register(GenericApplicationContext context) {
        context.getBeanFactory().registerSingleton("legacyBlock", mock(ExecutableBlock.class));
        context.getBeanFactory().registerSingleton("legacyCleanup", mock(AutomationExecutionListener.class));
        context.getBeanFactory().registerSingleton("legacyConsumer", mock(AutomationPluginListener.class));
    }
}
