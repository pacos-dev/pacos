package org.pacos.core.component.plugin.manager.data;

import java.nio.file.Path;
import java.util.Collections;
import java.util.HashSet;
import java.util.Map;
import java.util.List;
import java.util.ArrayList;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.pacos.core.component.plugin.manager.runtime.PluginHttpEndpoint;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import com.vaadin.flow.server.RequestHandler;
import com.vaadin.flow.shared.Registration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.pacos.base.component.setting.SettingTab;
import org.pacos.base.listener.PluginListener;
import org.pacos.base.listener.PluginShutdownPreparation;
import org.pacos.base.window.config.WindowConfig;
import org.pacos.base.window.DesktopWindow;
import org.config.util.TestWindowConfig;
import org.pacos.core.component.plugin.manager.runtime.PluginExtensions;
import org.pacos.core.component.plugin.manager.runtime.PluginRuntime;
import org.springframework.context.ApplicationContext;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.support.GenericApplicationContext;
import org.springframework.web.servlet.mvc.method.RequestMappingInfoHandlerMapping;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerAdapter;
import org.vaadin.addons.variablefield.provider.VariableProvider;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PluginDataLoaderTest {

    private ApplicationContext context;
    private PluginJar pluginJar;
    private PluginDataLoader pluginData;

    @BeforeEach
    void setUp() {
        context = mock(ApplicationContext.class);
        pluginJar = mock(PluginJar.class);
        when(pluginJar.getLibPath()).thenReturn(Path.of("/"));
        when(context.getBeansOfType(WindowConfig.class)).thenReturn(Collections.emptyMap());
        when(context.getBeansOfType(SettingTab.class)).thenReturn(Collections.emptyMap());
        when(context.getBeansOfType(VariableProvider.class)).thenReturn(Collections.emptyMap());
        when(context.getBeansOfType(PluginListener.class)).thenReturn(Collections.emptyMap());
        when(context.getBeansOfType(RequestHandler.class)).thenReturn(Collections.emptyMap());
        when(context.getBean(RequestMappingInfoHandlerMapping.class)).thenReturn(mock(RequestMappingInfoHandlerMapping.class));
        when(context.getBean(RequestMappingHandlerAdapter.class)).thenReturn(mock(RequestMappingHandlerAdapter.class));
        pluginData = new PluginDataLoader(context, pluginJar);
    }

    @Test
    void whenCreatePluginDataFromRuntimeThenUseOnlyExportedContracts() {
        var runtime = mock(PluginRuntime.class);
        var window = mock(WindowConfig.class);
        var setting = mock(SettingTab.class);
        var variable = mock(VariableProvider.class);
        var handler = mock(RequestHandler.class);
        when(runtime.discoverExtensions()).thenReturn(new PluginExtensions(
                Set.of(window), Set.of(setting), Set.of(variable), Set.of(handler)));

        var data = new PluginDataLoader(runtime);

        assertEquals(Set.of(window), data.getWindowConfigSet());
        assertEquals(Set.of(setting), data.getSettingsTab());
        assertEquals(Set.of(variable), data.getVariableProviders());
        assertEquals(Set.of(handler), data.getRequestHandlers());
        assertTrue(data.getPluginListeners().isEmpty());
        assertThrows(IllegalStateException.class, data::context);
        data.prepareForShutdown();
        data.close();

        verify(runtime).discoverExtensions();
        verify(runtime).prepareForShutdown();
        verify(runtime).close();
        assertTrue(data.isWindowShutdown());
    }

    @Test
    void whenWindowRuntimeIsStoppingThenRejectResolutionAndCreationUntilCancelled() {
        var runtime = mock(PluginRuntime.class);
        var config = new TestWindowConfig();
        var window = mock(DesktopWindow.class);
        when(runtime.discoverExtensions()).thenReturn(new PluginExtensions(
                Set.of(config), Set.of(), Set.of(), Set.of()));
        when(runtime.resolveWindowConfig(TestWindowConfig.class)).thenReturn(config);
        when(runtime.createWindow(config)).thenReturn(window);
        var data = new PluginDataLoader(runtime);
        data.beginWindowShutdown();

        assertThrows(IllegalStateException.class, () -> data.resolveWindowConfig(TestWindowConfig.class));
        assertThrows(IllegalStateException.class, () -> data.createWindow(config));
        verify(runtime, never()).resolveWindowConfig(TestWindowConfig.class);
        verify(runtime, never()).createWindow(config);

        data.cancelWindowShutdown();

        assertSame(config, data.resolveWindowConfig(TestWindowConfig.class));
        assertSame(window, data.createWindow(config));
    }

    @Test
    void whenResolveForeignWindowThenRejectBeforeCallingRuntime() {
        var runtime = mock(PluginRuntime.class);
        var config = new TestWindowConfig();
        when(runtime.discoverExtensions()).thenReturn(new PluginExtensions(
                Set.of(), Set.of(), Set.of(), Set.of()));
        var data = new PluginDataLoader(runtime);

        assertThrows(IllegalArgumentException.class, () -> data.resolveWindowConfig(TestWindowConfig.class));
        assertThrows(IllegalArgumentException.class, () -> data.createWindow(config));

        verify(runtime, never()).resolveWindowConfig(TestWindowConfig.class);
        verify(runtime, never()).createWindow(config);
    }

    @Test
    void whenHttpRequestIsActiveThenShutdownVetoesUntilRequestCompletes() throws Exception {
        var runtime = mock(PluginRuntime.class);
        var endpoint = mock(PluginHttpEndpoint.class);
        var request = new MockHttpServletRequest();
        var response = new MockHttpServletResponse();
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        when(runtime.discoverExtensions()).thenReturn(new PluginExtensions(
                Set.of(), Set.of(), Set.of(), Set.of()));
        when(runtime.httpEndpoint()).thenReturn(endpoint);
        when(endpoint.configured()).thenReturn(true);
        when(endpoint.dispatch(request, response)).thenAnswer(invocation -> {
            entered.countDown();
            assertTrue(release.await(5, TimeUnit.SECONDS));
            return true;
        });
        var data = new PluginDataLoader(runtime);
        try (var worker = Executors.newSingleThreadExecutor()) {
            var result = worker.submit(() -> data.dispatch(request, response));
            try {
                assertTrue(entered.await(5, TimeUnit.SECONDS));
                data.beginWindowShutdown();
                assertThrows(IllegalStateException.class, data::prepareForShutdown);
                assertThrows(IllegalStateException.class, data::close);
                verify(runtime, never()).prepareForShutdown();
                verify(runtime, never()).close();
                var rejected = new MockHttpServletResponse();
                assertTrue(data.dispatch(request, rejected));
                assertEquals(503, rejected.getStatus());
            } finally {
                release.countDown();
            }
            assertTrue(result.get(5, TimeUnit.SECONDS));
        }

        data.prepareForShutdown();
        data.close();

        verify(runtime).prepareForShutdown();
        verify(runtime).close();
    }

    @Test
    void whenHttpDispatchFailsThenReleaseAdmissionForShutdown() throws Exception {
        var runtime = mock(PluginRuntime.class);
        var endpoint = mock(PluginHttpEndpoint.class);
        var request = new MockHttpServletRequest();
        var response = new MockHttpServletResponse();
        when(runtime.discoverExtensions()).thenReturn(new PluginExtensions(
                Set.of(), Set.of(), Set.of(), Set.of()));
        when(runtime.httpEndpoint()).thenReturn(endpoint);
        when(endpoint.configured()).thenReturn(true);
        when(endpoint.dispatch(request, response)).thenThrow(new IllegalStateException("dispatch failed"));
        var data = new PluginDataLoader(runtime);

        assertThrows(IllegalStateException.class, () -> data.dispatch(request, response));
        data.beginWindowShutdown();
        data.prepareForShutdown();
        data.close();

        verify(runtime).prepareForShutdown();
        verify(runtime).close();
    }

    @Test
    void whenCreateExtensionSnapshotThenSourceChangesCannotModifyExports() {
        var windows = new HashSet<WindowConfig>();
        var window = mock(WindowConfig.class);
        windows.add(window);
        var snapshot = new PluginExtensions(windows, Set.of(), Set.of(), Set.of());

        windows.clear();

        assertEquals(Set.of(window), snapshot.windows());
        assertThrows(UnsupportedOperationException.class, snapshot.windows()::clear);
    }

    @Test
    void whenCreatePluginDataThenContextIsSet() {
        assertEquals(context, pluginData.context());
    }

    @Test
    void whenCreatePluginDataThenCollectionsAreInitialized() {
        assertNotNull(pluginData.getWindowConfigSet());
        assertNotNull(pluginData.getSettingsTab());
        assertNotNull(pluginData.getVariableProviders());
        assertNotNull(pluginData.getRequestHandlers());
        assertNotNull(pluginData.getRequestHandlerRegistration());
    }

    @Test
    void whenRuntimeHasMvcMappingThenExposeConfiguredHttpEndpoint() {
        assertTrue(pluginData.configured());
    }

    @Test
    void whenSetRequestHandlerRegistrationThenCopyIsStored() {
        RequestHandlerRegistration registration = new RequestHandlerRegistration(mock(Registration.class), mock(RequestHandler.class));
        Set<RequestHandlerRegistration> registrations = new HashSet<>(Set.of(registration));

        pluginData.setRequestHandlerRegistration(registrations);
        registrations.clear();

        assertEquals(Set.of(registration), pluginData.getRequestHandlerRegistration());
    }

    @Test
    void whenAddRequestHandlerRegistrationThenItIsStored() {
        RequestHandlerRegistration registration = new RequestHandlerRegistration(mock(Registration.class), mock(RequestHandler.class));

        pluginData.addRequestHandlerRegistration(registration);

        assertEquals(Set.of(registration), pluginData.getRequestHandlerRegistration());
    }

    @Test
    void whenPrepareHooksFailThenAttemptAllHooksAndAggregateFailuresForRetry() {
        var calls = new ArrayList<String>();
        var firstFailure = new IllegalStateException("First failed");
        var secondFailure = new IllegalStateException("Second failed");
        PluginShutdownPreparation first = () -> {
            calls.add("first");
            throw firstFailure;
        };
        PluginShutdownPreparation second = () -> {
            calls.add("second");
            throw secondFailure;
        };
        PluginShutdownPreparation third = () -> calls.add("third");
        when(context.getBeansOfType(PluginShutdownPreparation.class))
                .thenReturn(Map.of("a", first, "b", second, "c", third));

        var failure = assertThrows(IllegalStateException.class, pluginData::prepareForShutdown);

        assertEquals(List.of("first", "second", "third"), calls);
        assertEquals(2, failure.getSuppressed().length);
        assertSame(firstFailure, failure.getSuppressed()[0].getCause());
        assertSame(secondFailure, failure.getSuppressed()[1].getCause());
        verify(pluginJar, never()).closeClassLoader();

        calls.clear();
        assertThrows(IllegalStateException.class, pluginData::prepareForShutdown);
        assertEquals(List.of("first", "second", "third"), calls);
    }

    @Test
    void whenPluginContextHasParentHookThenInvokeOnlyLocalHook() {
        var parentHook = mock(PluginShutdownPreparation.class);
        var localHook = mock(PluginShutdownPreparation.class);
        try (var parent = new GenericApplicationContext(); var child = new GenericApplicationContext()) {
            parent.registerBean("parentHook", PluginShutdownPreparation.class, () -> parentHook);
            parent.refresh();
            child.setParent(parent);
            child.registerBean("localHook", PluginShutdownPreparation.class, () -> localHook);
            child.refresh();

            new PluginDataLoader(child).prepareForShutdown();

            verify(localHook).prepareForShutdown();
            verify(parentHook, never()).prepareForShutdown();
        }
    }

    @Test
    void whenCloseThenPluginJarAndContextAreClosed() {
        ConfigurableApplicationContext configurableContext = mock(ConfigurableApplicationContext.class);
        PluginDataLoader pluginDataWithConfigurableContext = new PluginDataLoader(configurableContext, pluginJar);
        pluginDataWithConfigurableContext.close();
        verify(pluginJar).closeClassLoader();
        verify(configurableContext).close();
    }

    @Test
    void whenContextCloseThrowsThenPluginJarIsRetainedForRetry() {
        ConfigurableApplicationContext configurableContext = mock(ConfigurableApplicationContext.class);
        doThrow(new IllegalStateException()).doNothing().when(configurableContext).close();
        PluginDataLoader pluginDataWithConfigurableContext = new PluginDataLoader(configurableContext, pluginJar);

        assertThrows(IllegalStateException.class, pluginDataWithConfigurableContext::close);

        verify(pluginJar, never()).closeClassLoader();
        pluginDataWithConfigurableContext.close();
        verify(pluginJar).closeClassLoader();
    }

    @Test
    void whenClassloaderCloseFailsThenRetryWithoutClosingContextAgain() {
        ConfigurableApplicationContext configurableContext = mock(ConfigurableApplicationContext.class);
        var runtime = new PluginDataLoader(configurableContext, pluginJar);
        doThrow(new IllegalStateException()).doNothing().when(pluginJar).closeClassLoader();

        assertThrows(IllegalStateException.class, runtime::close);
        runtime.close();

        verify(configurableContext).close();
        verify(pluginJar, times(2)).closeClassLoader();
    }

    @Test
    void whenCloseWithoutPluginJarThenConfigurableContextIsClosed() {
        ConfigurableApplicationContext configurableContext = mock(ConfigurableApplicationContext.class);
        PluginDataLoader pluginDataWithoutJar = new PluginDataLoader(configurableContext);

        pluginDataWithoutJar.close();

        verify(configurableContext).close();
    }

    @Test
    void whenCloseWithNonConfigurableContextThenPluginJarIsClosed() {
        PluginDataLoader pluginDataWithNonConfigurableContext = new PluginDataLoader(context, pluginJar);

        pluginDataWithNonConfigurableContext.close();

        verify(pluginJar).closeClassLoader();
    }
}
