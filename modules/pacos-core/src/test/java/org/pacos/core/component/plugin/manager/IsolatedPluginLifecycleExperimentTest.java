package org.pacos.core.component.plugin.manager;

import java.lang.ref.Reference;
import java.lang.ref.WeakReference;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.jar.JarOutputStream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;
import org.pacos.core.component.plugin.dto.PluginDTO;
import org.pacos.core.component.plugin.manager.data.PluginJar;
import org.pacos.core.component.plugin.manager.type.PluginStatusEnum;
import org.pacos.core.component.plugin.repository.PacosPluginRepository;
import org.pacos.core.component.plugin.service.PluginService;
import org.pacos.core.component.token.dto.ApiPrincipal;
import org.pacos.core.component.token.service.ApiAuthorizationService;
import org.pacos.core.config.api.PluginRequestFilter;
import org.pacos.plugin.probe.config.FailedRuntimeProbe;
import org.springdoc.core.properties.SwaggerUiConfigProperties;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockServletContext;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.context.support.GenericWebApplicationContext;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@Isolated("Uses global plugin registry and a temporary working directory")
@EnabledIfSystemProperty(named = "pacos.test.pluginIsolation.bundledProxy.jar", matches = ".+")
// The bounded GC polling loop verifies classloader reclamation rather than assuming a fixed completion time.
@SuppressWarnings("java:S2925")
class IsolatedPluginLifecycleExperimentTest {

    private static final String PROPERTY = "pacos.plugin.isolated-runtimes";

    @TempDir
    Path tempDir;

    private String previousDir;
    private String previousSelection;

    @BeforeEach
    void configureWorkingDirectory() {
        previousDir = System.getProperty("workingDir");
        previousSelection = System.getProperty(PROPERTY);
        System.setProperty("workingDir", tempDir.toString());
        System.setProperty(PROPERTY, "proxy, probe");
    }

    @AfterEach
    void restoreProperties() {
        restore("workingDir", previousDir);
        restore(PROPERTY, previousSelection);
    }

    @Test
    void whenInstallAndUninstallBundledProxyThenReleaseRuntimeAndArchiveFourTimes() throws Exception {
        System.clearProperty(PROPERTY);
        var plugin = plugin("proxy", "0.1.0-SNAPSHOT");
        var archive = new PluginJar(plugin).getLibPath();
        Files.createDirectories(archive.getParent());
        var retired = new ArrayList<WeakReference<ClassLoader>>();
        try (var host = host()) {
            var state = new PluginState();
            var manager = manager(host, state);
            for (int cycle = 0; cycle < 4; cycle++) {
                Files.copy(bundle(), archive);
                manager.addPlugin(plugin);
                assertTrue(manager.startPlugin(plugin).join());
                assertEquals(PluginStatusEnum.ON, state.getState(plugin));
                retired.add(verifyActivePlugin(host));
                manager.uninstallPlugin(plugin).join();
                assertNull(state.getState(plugin));
                assertFalse(Files.exists(archive));
                assertTrue(PluginResource.loadHttpEndpointForPluginName("proxy").isEmpty());
                assertTrue(PluginResource.getAllWindowConfig().isEmpty());
                assertTrue(host.isActive());
            }
            awaitCollection(retired);
            Reference.reachabilityFence(host);
        }
    }

    @Test
    void whenStartupCleanupFailsThenRetainRuntimeBlockRestartAndRetryUninstall() throws Exception {
        var plugin = plugin("probe", "1.0");
        var archive = new PluginJar(plugin).getLibPath();
        writeProbe(archive);
        try (var host = host()) {
            var state = new PluginState();
            var manager = manager(host, state);
            manager.addPlugin(plugin);
            assertFalse(manager.startPlugin(plugin).join());
            assertEquals(PluginStatusEnum.STOP_FAILED, state.getState(plugin));
            assertTrue(Files.exists(archive));
            assertTrue(PluginResource.getAllWindowConfig().isEmpty());

            assertFalse(manager.startPlugin(plugin).join());
            assertEquals(PluginStatusEnum.STOP_FAILED, state.getState(plugin));

            manager.uninstallPlugin(plugin).join();
            assertNull(state.getState(plugin));
            assertFalse(Files.exists(archive));
            assertTrue(host.isActive());
        }
    }

    private static WeakReference<ClassLoader> verifyActivePlugin(GenericWebApplicationContext host) throws Exception {
        var config = PluginResource.getAllWindowConfig().iterator().next();
        var owner = PluginResource.findWindowOwner(config.getClass()).orElseThrow();
        assertSame(config, owner.resolveWindowConfig(config.getClass()));
        var loader = config.getClass().getClassLoader();
        assertNotNull(loader);
        assertTrue(owner.configured());
        var auth = mock(ApiAuthorizationService.class);
        var principal = new ApiPrincipal("test", Set.of("proxy.api.server.read"));
        when(auth.authenticate("test-token")).thenReturn(Optional.of(principal));
        when(auth.isAuthorized(principal, owner.activationId(), "proxy", "proxy.api.server.read")).thenReturn(true);
        var filter = new PluginRequestFilter(auth);
        var request = new MockHttpServletRequest(host.getServletContext(), "GET", "/plugin/proxy/server");
        request.setServletPath("/plugin/proxy/server");
        request.addHeader("Authorization", "test-token");
        var response = new MockHttpServletResponse();
        filter.doFilter(request, response, (incoming, outgoing) -> {
            throw new IllegalStateException("Plugin endpoint did not handle request");
        });
        assertEquals(200, response.getStatus(), response.getContentAsString());
        assertTrue(response.getContentAsString().contains("\"servers\":[]"));
        return new WeakReference<>(loader);
    }

    private static GenericWebApplicationContext host() {
        var host = new GenericWebApplicationContext();
        var servletContext = new MockServletContext();
        host.setServletContext(servletContext);
        host.getEnvironment().setActiveProfiles("prod");
        host.refresh();
        servletContext.setAttribute(WebApplicationContext.ROOT_WEB_APPLICATION_CONTEXT_ATTRIBUTE, host);
        return host;
    }

    private static PluginManager manager(GenericWebApplicationContext host, PluginState state) {
        var swagger = new SwaggerUIConfigReload(new SwaggerUiConfigProperties(), state);
        var lifecycle = new PluginLifecycle(swagger, host, state);
        var repository = mock(PacosPluginRepository.class);
        var service = new PluginService(repository, state);
        var manager = new PluginManager(service, state, lifecycle);
        manager.initializePluginsOnApplicationReadyEvent();
        return manager;
    }

    private static PluginDTO plugin(String name, String version) {
        var plugin = new PluginDTO();
        plugin.setGroupId("org.pacos.plugin");
        plugin.setArtifactName(name);
        plugin.setVersion(version);
        return plugin;
    }

    private static Path bundle() {
        return Path.of(System.getProperty("pacos.test.pluginIsolation.bundledProxy.jar"));
    }

    private static void writeProbe(Path archive) throws Exception {
        Files.createDirectories(archive.getParent());
        String resource = FailedRuntimeProbe.class.getName().replace('.', '/') + ".class";
        try (var source = new JarFile(bundle().toFile());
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
            output.putNextEntry(new JarEntry(resource));
            try (var input = FailedRuntimeProbe.class.getResourceAsStream("/" + resource)) {
                input.transferTo(output);
            }
            output.closeEntry();
        }
    }

    private static void awaitCollection(List<WeakReference<ClassLoader>> retired) throws InterruptedException {
        long deadline = System.nanoTime() + Duration.ofSeconds(30).toNanos();
        while (retired.stream().anyMatch(reference -> !reference.refersTo(null)) && System.nanoTime() < deadline) {
            System.gc();
            Thread.sleep(100);
        }
        assertEquals(0, retired.stream().filter(reference -> !reference.refersTo(null)).count());
    }

    private static void restore(String name, String value) {
        if (value == null) {
            System.clearProperty(name);
        } else {
            System.setProperty(name, value);
        }
    }
}
