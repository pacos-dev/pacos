package org.pacos.runtime.spring;

import java.sql.DriverManager;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;
import org.pacos.base.automation.AutomationExecutionListener;
import org.pacos.base.automation.AutomationPluginListener;
import org.pacos.base.component.setting.SettingTab;
import org.pacos.base.listener.PluginListener;
import org.pacos.base.listener.PluginShutdownPreparation;
import org.pacos.base.window.config.WindowConfig;
import org.pacos.core.component.plugin.manager.runtime.ApiRequestAccess;
import org.pacos.core.component.plugin.manager.runtime.PluginActivationListener;
import org.pacos.core.component.plugin.manager.runtime.PluginActivationShutdownPreparation;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockServletConfig;
import org.springframework.mock.web.MockServletContext;
import org.springframework.web.util.ServletRequestPathUtils;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

@Isolated("Initializes a real Spring servlet context in the host test classloader")
class IsolatedSpringRuntimeTest {

    @Test
    void whenInitializeThenDiscoverOnlyRegisteredContracts() throws Exception {
        var host = new MockServletContext();
        var window = mock(WindowConfig.class);
        var settings = mock(SettingTab.class);
        var listener = mock(PluginActivationListener.class);
        var dependency = mock(PluginActivationShutdownPreparation.class);
        var automation = mock(AutomationPluginListener.class);
        var cleanup = mock(AutomationExecutionListener.class);
        var shutdown = mock(PluginShutdownPreparation.class);
        var runtime = new IsolatedSpringRuntime(new MockServletConfig(host, "coverage"),
                "coverageempty", new String[]{"test"}, Map.of(
                WindowConfig.class, window,
                SettingTab.class, settings,
                PluginActivationListener.class, listener,
                PluginActivationShutdownPreparation.class, dependency,
                AutomationPluginListener.class, automation,
                AutomationExecutionListener.class, cleanup,
                PluginShutdownPreparation.class, shutdown));
        try {
            runtime.initialize();
            var extensions = runtime.discoverExtensions();
            assertEquals(Set.of(window), extensions.windows());
            assertEquals(Set.of(settings), extensions.settings());
            assertTrue(extensions.variables().isEmpty());
            assertTrue(extensions.requestHandlers().isEmpty());
            assertSame(window, runtime.resolveWindowConfig(WindowConfig.class));
            assertSame(runtime, runtime.httpEndpoint());
            assertFalse(runtime.configured());
            assertFalse(runtime.exposesDocumentation("/missing"));
            assertEquals(Set.of(listener), runtime.activationListeners());
            assertEquals(Map.of(PluginActivationShutdownPreparation.class.getName(), dependency),
                    runtime.dependencyPreparations());
            assertTrue(runtime.discoverAutomationExtensions().blocks().isEmpty());
            assertEquals(java.util.List.of(cleanup), runtime.discoverAutomationExtensions().cleanupListeners());
            assertEquals(Set.of(automation), runtime.automationListeners());
            runtime.prepareForShutdown();
            verify(shutdown).prepareForShutdown();
            assertThrows(IllegalStateException.class, runtime::initialize);
        } finally {
            closeWithoutHostDrivers(runtime);
        }
    }

    @Test
    void whenShutdownPreparationFailsThenPreserveFailureForRetry() throws Exception {
        var shutdown = mock(PluginShutdownPreparation.class);
        var failure = new IllegalStateException("busy");
        doThrow(failure).doNothing().when(shutdown).prepareForShutdown();
        var runtime = new IsolatedSpringRuntime(new MockServletConfig(new MockServletContext(), "coverage"),
                "coverageempty", new String[0], Map.of(PluginShutdownPreparation.class, shutdown));
        try {
            runtime.initialize();
            var error = assertThrows(IllegalStateException.class, runtime::prepareForShutdown);
            assertEquals(1, error.getSuppressed().length);
            assertSame(failure, error.getSuppressed()[0].getCause());
            runtime.prepareForShutdown();
            verify(shutdown, times(2)).prepareForShutdown();
        } finally {
            closeWithoutHostDrivers(runtime);
        }
    }

    @Test
    void whenInitializeWithLegacyContextConsumerThenReject() {
        var runtime = new IsolatedSpringRuntime(new MockServletConfig(new MockServletContext(), "coverage"),
                "coverageempty", new String[0], Map.of(PluginListener.class, mock(PluginListener.class)));
        try {
            assertThrows(IllegalStateException.class, runtime::initialize);
        } finally {
            closeWithoutHostDrivers(runtime);
        }
    }

    @Test
    void whenCloseBeforeInitializationThenAllowRepeatedCleanup() {
        var runtime = new IsolatedSpringRuntime(new MockServletConfig(new MockServletContext(), "coverage"),
                "coverageempty", new String[0], Map.of());
        assertDoesNotThrow(runtime::prepareForShutdown);
        assertDoesNotThrow(() -> closeWithoutHostDrivers(runtime));
        assertDoesNotThrow(() -> closeWithoutHostDrivers(runtime));
    }

    @Test
    void whenDispatchPrivateControllerThenEnforcePermissionBeforeInvocation() throws Exception {
        var host = new MockServletContext();
        var runtime = new IsolatedSpringRuntime(new MockServletConfig(host, "apiprobe"),
                "apiprobe", new String[0], Map.of());
        try {
            runtime.initialize();
            assertTrue(runtime.configured());
            assertTrue(runtime.exposesDocumentation("/plugin/apiprobe/v3/api-docs"));
            assertFalse(runtime.exposesDocumentation("/missing"));
            var denied = dispatch(runtime, host, "POST", "/plugin/apiprobe/write", null,
                    new ApiRequestAccess(true, false, "apiprobe.api.read"::equals));
            assertEquals(403, denied.getStatus());
            var allowed = dispatch(runtime, host, "GET", "/plugin/apiprobe/read", "read",
                    new ApiRequestAccess(true, false, "apiprobe.api.read"::equals));
            assertEquals(200, allowed.getStatus());
            assertEquals("0", allowed.getContentAsString());
            var written = dispatch(runtime, host, "POST", "/plugin/apiprobe/write", null,
                    new ApiRequestAccess(true, false, "apiprobe.api.write"::equals));
            assertEquals(200, written.getStatus());
            assertEquals("1", written.getContentAsString());
        } finally {
            closeWithoutHostDrivers(runtime);
        }
    }

    @Test
    void whenDispatchUnknownPathThenDoNotClaimRequest() throws Exception {
        var host = new MockServletContext();
        var runtime = new IsolatedSpringRuntime(new MockServletConfig(host, "apiprobe"),
                "apiprobe", new String[0], Map.of());
        try {
            runtime.initialize();
            var request = new MockHttpServletRequest(host, "GET", "/not-mapped");
            request.setServletPath("/not-mapped");
            ServletRequestPathUtils.parseAndCache(request);
            assertFalse(runtime.dispatch(request, new MockHttpServletResponse()));
        } finally {
            closeWithoutHostDrivers(runtime);
        }
    }

    private static MockHttpServletResponse dispatch(IsolatedSpringRuntime runtime, MockServletContext host,
            String method, String path, String mode, ApiRequestAccess access) throws Exception {
        var request = new MockHttpServletRequest(host, method, path);
        request.setServletPath(path);
        if (mode != null) {
            request.setParameter("mode", mode);
        }
        request.setAttribute(ApiRequestAccess.ATTRIBUTE, access);
        var hostPath = ServletRequestPathUtils.parseAndCache(request);
        var response = new MockHttpServletResponse();
        assertTrue(runtime.dispatch(request, response));
        assertSame(hostPath, request.getAttribute(ServletRequestPathUtils.PATH_ATTRIBUTE));
        return response;
    }

    @Test
    void whenCloseThenDeregisterDriverRegisteredDuringVisibilityCheck() {
        var runtime = new IsolatedSpringRuntime(new MockServletConfig(new MockServletContext(), "coverage"),
                "coverageempty", new String[0], Map.of());
        var driver = mock(java.sql.Driver.class);
        try (var drivers = mockStatic(DriverManager.class)) {
            drivers.when(DriverManager::drivers).thenAnswer(call -> Stream.empty())
                    .thenAnswer(call -> Stream.of(driver));
            runtime.close();
            drivers.verify(() -> DriverManager.deregisterDriver(driver));
        }
    }

    private static void closeWithoutHostDrivers(IsolatedSpringRuntime runtime) {
        try (var drivers = mockStatic(DriverManager.class)) {
            drivers.when(DriverManager::drivers).thenAnswer(call -> Stream.empty());
            runtime.close();
        }
    }
}
