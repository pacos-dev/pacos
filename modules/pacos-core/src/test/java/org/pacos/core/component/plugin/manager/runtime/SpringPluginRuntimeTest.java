package org.pacos.core.component.plugin.manager.runtime;

import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.pacos.base.automation.AutomationExecutionListener;
import org.pacos.base.automation.AutomationExtensions;
import org.pacos.base.automation.AutomationPluginListener;
import org.pacos.base.automation.ExecutableBlock;
import org.pacos.core.component.plugin.manager.data.PluginJar;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.support.GenericApplicationContext;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

class SpringPluginRuntimeTest {

    @Test
    void whenCallCloseArchiveBeforeContextThenRejectRelease() {
        var context = mock(ConfigurableApplicationContext.class);
        var jar = mock(PluginJar.class);
        var runtime = new SpringPluginRuntime(context, jar);

        assertThrows(IllegalStateException.class, runtime::closeArchive);

        verify(jar, never()).closeClassLoader();
        verify(context, never()).close();
    }

    @Test
    void whenCallCloseAfterContextFailureThenRetryInOrder() {
        var context = mock(ConfigurableApplicationContext.class);
        var jar = mock(PluginJar.class);
        var runtime = new SpringPluginRuntime(context, jar);
        doThrow(new IllegalStateException("busy")).doNothing().when(context).close();

        assertThrows(IllegalStateException.class, runtime::close);
        verify(jar, never()).closeClassLoader();

        runtime.close();

        var order = inOrder(context, jar);
        order.verify(context, times(2)).close();
        order.verify(jar).closeClassLoader();
    }

    @Test
    void whenCallCloseAfterArchiveFailureThenOnlyRetryArchive() {
        var context = mock(ConfigurableApplicationContext.class);
        var jar = mock(PluginJar.class);
        var runtime = new SpringPluginRuntime(context, jar);
        doThrow(new IllegalStateException("archive busy")).doNothing().when(jar).closeClassLoader();

        assertThrows(IllegalStateException.class, runtime::close);
        runtime.close();

        var order = inOrder(context, jar);
        order.verify(context).close();
        order.verify(jar, times(2)).closeClassLoader();
    }

    @Test
    void whenDiscoverAutomationExtensionsThenIgnoreLegacyCamundaBeans() {
        try (var context = new GenericApplicationContext()) {
            LegacyAutomationFixture.register(context);
            context.refresh();
            var runtime = new SpringPluginRuntime(context, null);

            assertEquals(new AutomationExtensions(List.of(), List.of()), runtime.discoverAutomationExtensions());
            assertEquals(Set.of(), runtime.automationListeners());
        }
    }

    @Test
    void whenDiscoverMixedAutomationBeansThenReturnOnlySupportedContract() {
        try (var context = new GenericApplicationContext()) {
            LegacyAutomationFixture.register(context);
            var block = mock(ExecutableBlock.class);
            var cleanup = mock(AutomationExecutionListener.class);
            var consumer = mock(AutomationPluginListener.class);
            context.getBeanFactory().registerSingleton("block", block);
            context.getBeanFactory().registerSingleton("cleanup", cleanup);
            context.getBeanFactory().registerSingleton("consumer", consumer);
            context.refresh();
            var runtime = new SpringPluginRuntime(context, null);

            assertEquals(new AutomationExtensions(List.of(block), List.of(cleanup)),
                    runtime.discoverAutomationExtensions());
            assertEquals(Set.of(consumer), runtime.automationListeners());
        }
    }
}
