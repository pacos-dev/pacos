package org.pacos.core.component.plugin.manager.runtime;

import org.junit.jupiter.api.Test;
import org.pacos.core.component.plugin.manager.data.PluginJar;
import org.springframework.context.ConfigurableApplicationContext;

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
}
