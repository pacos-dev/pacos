package org.pacos.core.component.plugin.manager.runtime;

import java.lang.ref.Reference;
import java.lang.ref.WeakReference;
import java.nio.file.Files;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Path;
import java.sql.DriverManager;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.jar.JarOutputStream;

import org.hsqldb.jdbc.JDBCDriver;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;
import org.pacos.base.component.tab.TabSheetStateKey;
import org.pacos.base.credential.CredentialService;
import org.pacos.base.security.SecretEncryptionService;
import org.pacos.base.variable.VariableProcessor;
import org.pacos.core.component.credential.service.CredentialVaultService;
import org.pacos.runtime.spring.IsolatedSpringRuntime;
import org.springframework.web.context.support.GenericWebApplicationContext;
import org.pacos.base.component.tab.TabSheetStateStore;
import org.pacos.base.component.workbench.WorkbenchKey;
import org.pacos.base.component.workbench.WorkbenchStateStore;
import org.pacos.core.component.plugin.dto.PluginDTO;
import org.pacos.core.component.plugin.manager.data.PluginDataLoader;
import org.pacos.core.component.plugin.manager.data.PluginJar;
import org.pacos.core.config.PacosJsonConfiguration;
import org.pacos.plugin.probe.config.ContractBoundaryProbe;
import org.pacos.plugin.probe.config.LegacyAutomationProbe;
import org.springframework.context.support.GenericApplicationContext;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockServletConfig;
import org.springframework.mock.web.MockServletContext;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.util.ServletRequestPathUtils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.verify;

@Isolated("Uses a temporary plugin working directory")
// The bounded GC polling loop verifies classloader reclamation rather than assuming a fixed completion time.
@SuppressWarnings("java:S2925")
class IsolatedPluginRuntimeFactoryTest {

    @TempDir
    Path tempDir;

    private String previousDir;

    @BeforeEach
    void prepareDirectory() {
        previousDir = System.getProperty("workingDir");
        System.setProperty("workingDir", tempDir.toString());
    }

    @AfterEach
    void restoreDirectory() {
        if (previousDir == null) {
            System.clearProperty("workingDir");
        } else {
            System.setProperty("workingDir", previousDir);
        }
    }

    @Test
    void whenExportHostServicesThenExposeOnlyExplicitScopedContracts() {
        try (var host = new GenericApplicationContext()) {
            var tabs = mock(TabSheetStateStore.class);
            var workbench = mock(WorkbenchStateStore.class);
            host.getBeanFactory().registerSingleton("tabs", tabs);
            host.getBeanFactory().registerSingleton("workbench", workbench);
            host.getBeanFactory().registerSingleton("internal", new StringBuilder("internal"));
            host.getBeanFactory().registerSingleton("pacosObjectMapper", new PacosJsonConfiguration().pacosObjectMapper());
            host.refresh();
            var factory = new IsolatedPluginRuntimeFactory(host);

            var exports = factory.exports("proxy");

            assertEquals(Set.of(TabSheetStateStore.class, WorkbenchStateStore.class), exports.keySet());
            var tabStore = TabSheetStateStore.class.cast(exports.get(TabSheetStateStore.class));
            var workbenchStore = WorkbenchStateStore.class.cast(exports.get(WorkbenchStateStore.class));
            var tabKey = new TabSheetStateKey("proxy", "tabs");
            var workbenchKey = new WorkbenchKey("proxy", "layout");
            when(tabs.load(tabKey)).thenReturn(Optional.empty());
            when(workbench.load(workbenchKey)).thenReturn(Optional.empty());
            assertEquals(Optional.empty(), tabStore.load(tabKey));
            assertEquals(Optional.empty(), workbenchStore.load(workbenchKey));
            var foreignTab = new TabSheetStateKey("other", "tabs");
            var foreignWorkbench = new WorkbenchKey("other", "layout");
            assertThrows(IllegalArgumentException.class, () -> tabStore.load(foreignTab));
            assertThrows(IllegalArgumentException.class, () -> workbenchStore.load(foreignWorkbench));
            assertThrows(UnsupportedOperationException.class, exports::clear);
        }
    }

    @Test
    @EnabledIfSystemProperty(named = "pacos.test.pluginIsolation.bundledProxy.jar", matches = ".+")
    void whenRestartBundledProxyThenKeepHostContextAndReleaseEveryPrivateRuntime() throws Exception {
        var plugin = new PluginDTO();
        plugin.setGroupId("org.pacos.plugin");
        plugin.setArtifactName("proxy");
        plugin.setVersion("0.1.0-SNAPSHOT");
        var archive = new PluginJar(plugin).getLibPath();
        Files.createDirectories(archive.getParent());
        Files.copy(Path.of(System.getProperty("pacos.test.pluginIsolation.bundledProxy.jar")), archive);
        Class.forName(JDBCDriver.class.getName(), true, JDBCDriver.class.getClassLoader());
        assertTrue(hostDriverRegistered());
        var originalLoader = Thread.currentThread().getContextClassLoader();
        var retired = new ArrayList<WeakReference<ClassLoader>>();
        try (var host = new GenericApplicationContext()) {
            host.getEnvironment().setActiveProfiles("prod");
            host.getBeanFactory().registerSingleton("internal", new StringBuilder("internal"));
            host.getBeanFactory().registerSingleton("pacosObjectMapper", new PacosJsonConfiguration().pacosObjectMapper());
            host.refresh();
            var servletContext = new MockServletContext();
            servletContext.setAttribute(WebApplicationContext.ROOT_WEB_APPLICATION_CONTEXT_ATTRIBUTE, host);
            var originalAttributes = Set.copyOf(Collections.list(servletContext.getAttributeNames()));
            var config = new MockServletConfig(servletContext, "proxy-isolated");
            var factory = new IsolatedPluginRuntimeFactory(host);
            for (int cycle = 0; cycle < 4; cycle++) {
                retired.add(cycle(factory, plugin, config));
                assertSame(originalLoader, Thread.currentThread().getContextClassLoader());
                assertTrue(host.isActive());
                assertSame(host, servletContext.getAttribute(WebApplicationContext.ROOT_WEB_APPLICATION_CONTEXT_ATTRIBUTE));
                assertEquals(originalAttributes, Set.copyOf(Collections.list(servletContext.getAttributeNames())));
                assertTrue(hostDriverRegistered());
            }
            awaitCollection(retired);
            Reference.reachabilityFence(host);
        }
    }

    @Test
    @EnabledIfSystemProperty(named = "pacos.test.pluginIsolation.bundledProxy.jar", matches = ".+")
    void whenCreatePrivateContextThenInjectOnlyExportedContractsWithoutHostBeanAccess() throws Exception {
        var plugin = new PluginDTO();
        plugin.setGroupId("org.pacos.plugin");
        plugin.setArtifactName("probe");
        plugin.setVersion("1.0");
        var archive = new PluginJar(plugin).getLibPath();
        Files.createDirectories(archive.getParent());
        String resource = ContractBoundaryProbe.class.getName().replace('.', '/') + ".class";
        try (var source = new JarFile(System.getProperty("pacos.test.pluginIsolation.bundledProxy.jar"));
             var output = new JarOutputStream(Files.newOutputStream(archive))) {
            for (var entry : source.stream().filter(candidate -> !candidate.isDirectory()
                    && candidate.getName().startsWith("META-INF/pacos/lib/")).toList()) {
                output.putNextEntry(new JarEntry(entry.getName()));
                try (var input = source.getInputStream(entry)) {
                    input.transferTo(output);
                }
                output.closeEntry();
            }
            int separator = resource.indexOf('/');
            while (separator >= 0) {
                output.putNextEntry(new JarEntry(resource.substring(0, separator + 1)));
                output.closeEntry();
                separator = resource.indexOf('/', separator + 1);
            }
            for (Class<?> type : List.of(ContractBoundaryProbe.class, LegacyAutomationProbe.class)) {
                String classResource = type.getName().replace('.', '/') + ".class";
                output.putNextEntry(new JarEntry(classResource));
                try (var input = type.getResourceAsStream("/" + classResource)) {
                    input.transferTo(output);
                }
                output.closeEntry();
            }
        }
        try (var host = new GenericApplicationContext()) {
            var tabs = mock(TabSheetStateStore.class);
            var key = new TabSheetStateKey("probe", "contract");
            when(tabs.load(key)).thenAnswer(call -> {
                assertSame(host.getClassLoader(), Thread.currentThread().getContextClassLoader());
                return Optional.empty();
            });
            host.getBeanFactory().registerSingleton("tabs", tabs);
            host.getBeanFactory().registerSingleton("internal", new StringBuilder("internal"));
            host.getBeanFactory().registerSingleton("pacosObjectMapper", new PacosJsonConfiguration().pacosObjectMapper());
            host.refresh();
            var servletContext = new MockServletContext();
            servletContext.setAttribute(WebApplicationContext.ROOT_WEB_APPLICATION_CONTEXT_ATTRIBUTE, host);
            servletContext.setAttribute("host-only", Boolean.TRUE);
            var factory = new IsolatedPluginRuntimeFactory(host);
            var originalLoader = Thread.currentThread().getContextClassLoader();
            var runtime = open(factory, plugin, new MockServletConfig(servletContext, "probe"));
            try {
                assertFalse(runtime.httpEndpoint().configured());
                var automation = runtime.discoverAutomationExtensions();
                assertTrue(automation.blocks().isEmpty());
                assertEquals(1, automation.cleanupListeners().size());
                automation.cleanupListeners().getFirst().executionTerminated("probe");
                verify(tabs).load(key);
                assertSame(originalLoader, Thread.currentThread().getContextClassLoader());
                assertEquals(Boolean.TRUE, servletContext.getAttribute("host-only"));
                assertFalse(Collections.list(servletContext.getAttributeNames()).contains("probe-ready"));
            } finally {
                runtime.prepareForShutdown();
                runtime.close();
            }
            assertTrue(host.isActive());
            assertSame(host, servletContext.getAttribute(WebApplicationContext.ROOT_WEB_APPLICATION_CONTEXT_ATTRIBUTE));
        }
    }

    @Test
    void whenOpenWithoutServletContextThenRejectBeforeLoadingArchive() {
        try (var host = new GenericApplicationContext()) {
            host.refresh();
            var factory = new IsolatedPluginRuntimeFactory(host);
            var plugin = plugin();
            var jar = mock(PluginJar.class);
            assertThrows(IllegalStateException.class, () -> factory.open(plugin, jar));
            verifyNoInteractions(jar);
        }
    }

    @Test
    void whenOpenFromParentLoaderThenRejectUnisolatedBridge() throws Exception {
        try (var host = new GenericWebApplicationContext();
             var loader = new URLClassLoader(new URL[0], getClass().getClassLoader())) {
            host.setServletContext(new MockServletContext());
            host.refresh();
            var factory = new IsolatedPluginRuntimeFactory(host);
            var plugin = plugin();
            var jar = mock(PluginJar.class);
            when(jar.getPluginClassLoader()).thenReturn(loader);
            assertThrows(IllegalStateException.class, () -> factory.open(plugin, jar));
        }
    }

    @Test
    void whenOpenFromPlatformSourceThenRestoreCallerClassLoader() throws Exception {
        var original = Thread.currentThread().getContextClassLoader();
        URL source = IsolatedSpringRuntime.class.getProtectionDomain().getCodeSource().getLocation();
        try (var host = new GenericWebApplicationContext();
             var loader = new RuntimeBridgeLoader(source, getClass().getClassLoader())) {
            host.setServletContext(new MockServletContext());
            host.refresh();
            var factory = new IsolatedPluginRuntimeFactory(host);
            var plugin = plugin();
            var jar = mock(PluginJar.class);
            when(jar.getPluginClassLoader()).thenReturn(loader);
            var runtime = factory.open(plugin, jar);
            try {
                assertTrue(runtime instanceof IsolatedPluginRuntime);
                assertSame(original, Thread.currentThread().getContextClassLoader());
            } finally {
                runtime.close();
            }
            assertSame(original, Thread.currentThread().getContextClassLoader());
            verify(jar).closeClassLoader();
        }
    }

    @Test
    void whenExportAdditionalServicesThenReturnOnlySharedFacades() {
        try (var host = new GenericApplicationContext()) {
            var credentials = mock(CredentialVaultService.class);
            var variables = mock(VariableProcessor.class);
            var encryption = mock(SecretEncryptionService.class);
            host.getBeanFactory().registerSingleton("credentials", credentials);
            host.getBeanFactory().registerSingleton("variables", variables);
            host.getBeanFactory().registerSingleton("encryption", encryption);
            host.refresh();
            var exports = new IsolatedPluginRuntimeFactory(host).exports("probe");
            assertEquals(Set.of(CredentialService.class, VariableProcessor.class, SecretEncryptionService.class),
                    exports.keySet());
            assertNotSame(credentials, exports.get(CredentialService.class));
            assertNotSame(variables, exports.get(VariableProcessor.class));
            assertNotSame(encryption, exports.get(SecretEncryptionService.class));
        }
    }

    private static PluginDTO plugin() {
        var plugin = new PluginDTO();
        plugin.setGroupId("org.pacos.plugin");
        plugin.setArtifactName("coverageempty");
        plugin.setVersion("1.0");
        return plugin;
    }

    private static final class RuntimeBridgeLoader extends URLClassLoader {
        private RuntimeBridgeLoader(URL source, ClassLoader parent) {
            super(new URL[]{source}, parent);
        }

        @Override
        protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
            if (!name.startsWith("org.pacos.runtime.spring.")) {
                return super.loadClass(name, resolve);
            }
            synchronized (getClassLoadingLock(name)) {
                Class<?> type = findLoadedClass(name);
                if (type == null) {
                    type = findClass(name);
                }
                if (resolve) {
                    resolveClass(type);
                }
                return type;
            }
        }
    }

    private static InitializablePluginRuntime open(IsolatedPluginRuntimeFactory factory, PluginDTO plugin,
                                                   MockServletConfig config) throws Exception {
        var jar = factory.archive(plugin);
        var runtime = factory.open(plugin, jar, config);
        try {
            runtime.initialize();
            return runtime;
        } catch (Exception | Error failure) {
            runtime.close();
            throw failure;
        }
    }

    private static WeakReference<ClassLoader> cycle(IsolatedPluginRuntimeFactory factory, PluginDTO plugin,
                                                     MockServletConfig config) throws Exception {
        var runtime = open(factory, plugin, config);
        try {
            var owner = new PluginDataLoader(runtime);
            assertThrows(IllegalStateException.class, owner::context);
            assertTrue(owner.configured());
            assertTrue(owner.exposesDocumentation("/plugin/proxy/v3/api-docs"));
            assertEquals(1, owner.getWindowConfigSet().size());
            assertEquals(1, owner.getSettingsTab().size());
            assertFalse(owner.getRequestHandlers().isEmpty());
            assertTrue(owner.discoverPermissions().stream().anyMatch(permission -> permission.getKey().equals("proxy.view")));
            var window = owner.getWindowConfigSet().iterator().next();
            var loader = window.getClass().getClassLoader();
            assertTrue(loader instanceof PluginClassLoader);
            assertSame(window, owner.resolveWindowConfig(window.getClass()));
            var request = new MockHttpServletRequest(config.getServletContext(), "GET", "/plugin/proxy/server");
            request.setServletPath("/plugin/proxy/server");
            request.setAttribute(ApiRequestAccess.ATTRIBUTE,
                    new ApiRequestAccess(true, false, "proxy.api.server.read"::equals));
            var hostPath = ServletRequestPathUtils.parseAndCache(request);
            var originalAttributes = Set.copyOf(Collections.list(request.getAttributeNames()));
            var response = new MockHttpServletResponse();
            assertTrue(owner.dispatch(request, response));
            assertSame(hostPath, request.getAttribute(ServletRequestPathUtils.PATH_ATTRIBUTE));
            assertEquals(originalAttributes, Set.copyOf(Collections.list(request.getAttributeNames())));
            assertEquals(200, response.getStatus(), response.getContentAsString());
            assertTrue(response.getContentAsString().contains("\"servers\":[]"), response.getContentAsString());
            owner.beginWindowShutdown();
            owner.prepareForShutdown();
            return new WeakReference<>(loader);
        } finally {
            runtime.close();
        }
    }

    private static boolean hostDriverRegistered() {
        return DriverManager.drivers().anyMatch(driver -> driver.getClass() == JDBCDriver.class);
    }

    private static void awaitCollection(List<WeakReference<ClassLoader>> retired) throws InterruptedException {
        long deadline = System.nanoTime() + Duration.ofSeconds(30).toNanos();
        while (retired.stream().anyMatch(reference -> !reference.refersTo(null)) && System.nanoTime() < deadline) {
            System.gc();
            Thread.sleep(100);
        }
        assertEquals(0, retired.stream().filter(reference -> !reference.refersTo(null)).count(),
                "Retained isolated runtime classloaders");
    }
}
