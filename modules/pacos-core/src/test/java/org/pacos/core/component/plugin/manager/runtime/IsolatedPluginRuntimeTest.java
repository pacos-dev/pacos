package org.pacos.core.component.plugin.manager.runtime;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.Test;
import org.pacos.base.automation.AutomationExtensions;
import org.pacos.base.automation.AutomationPluginListener;
import org.pacos.base.window.config.WindowConfig;
import org.pacos.core.component.plugin.manager.data.PluginJar;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class IsolatedPluginRuntimeTest {

    private final PluginJar jar = mock(PluginJar.class);
    private final InitializablePluginRuntime delegate = mock(InitializablePluginRuntime.class);
    private final ClassLoader loader = new ClassLoader() {};
    private final IsolatedPluginRuntime runtime = new IsolatedPluginRuntime(jar, loader, delegate, "probe");

    @Test
    void whenInitializeThenUsePrivateLoaderAndRestoreCaller() throws Exception {
        var original = Thread.currentThread().getContextClassLoader();
        doAnswer(call -> {
            assertSame(loader, Thread.currentThread().getContextClassLoader());
            return null;
        }).when(delegate).initialize();
        runtime.initialize();
        verify(delegate).initialize();
        assertSame(original, Thread.currentThread().getContextClassLoader());
    }

    @Test
    void whenScopedCallFailsThenRestoreCaller() {
        var original = Thread.currentThread().getContextClassLoader();
        var failure = new IllegalStateException("failure");
        assertSame(failure, assertThrows(IllegalStateException.class, () ->
                IsolatedPluginRuntime.scoped(loader, () -> { throw failure; })));
        assertSame(original, Thread.currentThread().getContextClassLoader());
    }

    @Test
    void whenDispatchThenUsePrivateEndpoint() throws Exception {
        var endpoint = mock(PluginHttpEndpoint.class);
        var request = mock(HttpServletRequest.class);
        var response = mock(HttpServletResponse.class);
        when(delegate.httpEndpoint()).thenReturn(endpoint);
        when(endpoint.configured()).thenReturn(true);
        when(endpoint.exposesDocumentation("/docs")).thenReturn(true);
        when(endpoint.dispatch(request, response)).thenAnswer(call -> {
            assertSame(loader, Thread.currentThread().getContextClassLoader());
            return true;
        });
        assertSame(runtime, runtime.httpEndpoint());
        assertTrue(runtime.configured());
        assertTrue(runtime.exposesDocumentation("/docs"));
        assertTrue(runtime.dispatch(request, response));
    }

    @Test
    void whenDiscoverExtensionsWithHandlerThenReturnDelegateExtensions() {
        var handler = mock(com.vaadin.flow.server.RequestHandler.class);
        var extensions = new PluginExtensions(Set.of(), Set.of(), Set.of(), Set.of(handler));
        when(delegate.discoverExtensions()).thenReturn(extensions);
        assertSame(extensions, runtime.discoverExtensions());
    }

    @Test
    void whenNotifyActivationThenUsePrivateLoader() {
        var listener = mock(PluginActivationListener.class);
        var activation = new PluginActivation(UUID.randomUUID(), "org.pacos.plugin", "probe", "1");
        when(delegate.activationListeners()).thenReturn(Set.of(listener));
        doAnswer(call -> {
            assertSame(loader, Thread.currentThread().getContextClassLoader());
            return null;
        }).when(listener).initialized(activation, Set.of());
        var wrapper = runtime.activationListeners().iterator().next();
        wrapper.initialized(activation, Set.of());
        wrapper.removed(activation);
        verify(listener).initialized(activation, Set.of());
        verify(listener).removed(activation);
    }

    @Test
    void whenDiscoverDependencyPreparationThenWrapCallback() {
        var preparation = mock(PluginActivationShutdownPreparation.class);
        var activation = new PluginActivation(UUID.randomUUID(), "org.pacos.plugin", "probe", "1");
        when(delegate.dependencyPreparations()).thenReturn(Map.of("probe", preparation));
        doAnswer(call -> {
            assertSame(loader, Thread.currentThread().getContextClassLoader());
            return null;
        }).when(preparation).prepareForDependencyShutdown(activation);
        runtime.dependencyPreparations().get("probe").prepareForDependencyShutdown(activation);
        verify(preparation).prepareForDependencyShutdown(activation);
    }

    @Test
    void whenNotifyAutomationThenUsePrivateLoader() {
        var activation = UUID.randomUUID();
        var extensions = new AutomationExtensions(List.of(), List.of());
        var listener = mock(AutomationPluginListener.class);
        when(delegate.discoverAutomationExtensions()).thenReturn(extensions);
        when(delegate.automationListeners()).thenReturn(Set.of(listener));
        assertSame(extensions, runtime.discoverAutomationExtensions());
        doAnswer(call -> {
            assertSame(loader, Thread.currentThread().getContextClassLoader());
            return null;
        }).when(listener).pluginInitialized(activation, extensions);
        var wrapper = runtime.automationListeners().iterator().next();
        wrapper.pluginInitialized(activation, extensions);
        wrapper.prepareForDependencyShutdown(activation);
        wrapper.pluginRemoved(activation);
        verify(listener).pluginInitialized(activation, extensions);
        verify(listener).prepareForDependencyShutdown(activation);
        verify(listener).pluginRemoved(activation);
    }

    @Test
    void whenCloseTwiceThenCloseDelegateOnlyOnce() {
        runtime.prepareForShutdown();
        runtime.close();
        runtime.close();
        verify(delegate).prepareForShutdown();
        verify(delegate).close();
        verify(jar, times(2)).closeClassLoader();
    }

    @Test
    void whenCloseFailsThenRetryDelegateBeforeClosingJar() {
        doThrow(new IllegalStateException("failed")).doNothing().when(delegate).close();
        assertThrows(IllegalStateException.class, runtime::close);
        verify(jar, never()).closeClassLoader();
        runtime.close();
        verify(delegate, times(2)).close();
        verify(jar).closeClassLoader();
    }

    @Test
    void whenResolveWindowThenUseDelegate() {
        var config = mock(WindowConfig.class);
        when(delegate.resolveWindowConfig(WindowConfig.class)).thenReturn(config);
        assertSame(config, runtime.resolveWindowConfig(WindowConfig.class));
        runtime.createWindow(config);
        verify(delegate).createWindow(config);
    }
}
