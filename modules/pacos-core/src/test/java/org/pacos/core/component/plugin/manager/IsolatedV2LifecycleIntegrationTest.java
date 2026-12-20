package org.pacos.core.component.plugin.manager;

import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.jar.JarOutputStream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;
import org.pacos.core.component.plugin.dto.PluginDTO;
import org.pacos.core.component.plugin.manager.data.PluginJar;
import org.pacos.core.component.plugin.manager.runtime.PluginClassLoader;
import org.pacos.core.component.plugin.manager.type.PluginStatusEnum;
import org.pacos.core.component.plugin.repository.PacosPluginRepository;
import org.pacos.core.component.plugin.service.PluginService;
import org.pacos.plugin.probe.config.V2InitializationProbe;
import org.springdoc.core.properties.SwaggerUiConfigProperties;
import org.springframework.mock.web.MockServletContext;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.context.support.GenericWebApplicationContext;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

@Isolated("Uses the plugin registry and system properties")
@EnabledIfSystemProperty(named = "pacos.test.v2.bundle.jar", matches = ".+")
@EnabledIfSystemProperty(named = "pacos.test.ideServletJar", matches = ".+")
class IsolatedV2LifecycleIntegrationTest {
    @TempDir Path temp;
    private String previousDir;
    private String previousSignal;

    @AfterEach void restore() {
        set("workingDir", previousDir);
        set("pacos.test.v2.signal", previousSignal);
    }

    @Test void whenPrivateSpringInitializationFailsThenReleaseAndRestartSameV2Plugin() throws Exception {
        previousDir = System.getProperty("workingDir");
        previousSignal = System.getProperty("pacos.test.v2.signal");
        System.setProperty("workingDir", temp.toString());
        Path marker = temp.resolve("spring-entered");
        System.setProperty("pacos.test.v2.signal", marker.toString());
        PluginDTO plugin = new PluginDTO();
        plugin.setGroupId("org.pacos.plugin");
        plugin.setArtifactName("probe");
        plugin.setVersion("1.0");
        Path archive = new PluginJar(plugin).getLibPath();
        Files.createDirectories(archive.getParent());
        writeV2(archive);
        assertTrue(Files.exists(archive));
        try (GenericWebApplicationContext host = host(); var worker = Executors.newSingleThreadExecutor()) {
            PluginState state = new PluginState();
            PluginLifecycle lifecycle = new PluginLifecycle(
                    new SwaggerUIConfigReload(new SwaggerUiConfigProperties(), state), host, state);
            PluginManager manager = new PluginManager(new PluginService(mock(PacosPluginRepository.class), state),
                    state, lifecycle);
            manager.initializePluginsOnApplicationReadyEvent();
            manager.addPlugin(plugin);
            Set<Path> existingLibraries = extractedPaths();
            Object preparer = ReflectionTestUtils.getField(lifecycle, "isolatedV2Preparer");
            Path servlet = Path.of(System.getProperty("pacos.test.ideServletJar"));
            try (URLClassLoader loader = new URLClassLoader(new URL[]{servlet.toUri().toURL()}, getClass().getClassLoader())) {
                Class<?> indexType = Class.forName("org.pacos.core.component.plugin.manager.runtime.HostContractRuntimeIndex");
                var create = indexType.getDeclaredMethod("create", ClassLoader.class);
                create.setAccessible(true);
                ReflectionTestUtils.setField(preparer, "host", create.invoke(null, loader));
            }
            var start = worker.submit(() -> manager.startPlugin(plugin).join());
            Object[] capturedRuntime = new Object[2];
            try {
                await(marker, start);
                assertEquals("spring-bean-initialization", Files.readString(marker));
                assertEquals(PluginStatusEnum.INITIALIZATION, state.getState(plugin));
                assertNotEquals(existingLibraries, extractedPaths());
                Map<?, ?> retained = (Map<?, ?>) ReflectionTestUtils.getField(lifecycle, "retainedStartupContexts");
                Object startup = retained.get(plugin);
                assertNotNull(startup);
                Object callback = ReflectionTestUtils.getField(startup, "prepare");
                assertNotNull(callback);
                var captured = callback.getClass().getDeclaredFields()[0];
                captured.setAccessible(true);
                Object runtime = captured.get(callback);
                Object pluginLoader = ReflectionTestUtils.getField(runtime, "loader");
                assertInstanceOf(PluginClassLoader.class, pluginLoader);
                assertSame(pluginLoader, ((PluginClassLoader) pluginLoader)
                        .loadClass(V2InitializationProbe.class.getName()).getClassLoader());
                capturedRuntime[0] = runtime;
                capturedRuntime[1] = pluginLoader;
                assertEquals(false, ReflectionTestUtils.getField(runtime, "runtimeClosed"));
                assertEquals(false, ReflectionTestUtils.getField(pluginLoader, "archiveClosed"));
            } finally {
                Files.writeString(temp.resolve("release"), "continue");
            }
            assertFalse(start.get());
            assertEquals(PluginStatusEnum.ERROR, state.getState(plugin));
            assertTrue(((Map<?, ?>) ReflectionTestUtils.getField(lifecycle, "retainedStartupContexts")).isEmpty());
            assertEquals(true, ReflectionTestUtils.getField(capturedRuntime[0], "runtimeClosed"));
            assertEquals(true, ReflectionTestUtils.getField(capturedRuntime[1], "archiveClosed"));
            assertEquals(existingLibraries, extractedPaths());
            assertTrue(PluginResource.getAllWindowConfig().isEmpty());
            assertTrue(PluginResource.loadHttpEndpointForPluginName("probe").isEmpty());
            assertTrue(host.isActive());
            System.clearProperty("pacos.test.v2.signal");
            assertTrue(manager.startPlugin(plugin).join());
            assertEquals(PluginStatusEnum.ON, state.getState(plugin));
            assertTrue(manager.stopPlugin(plugin).join());
            assertEquals(PluginStatusEnum.OFF, state.getState(plugin));
            assertEquals(existingLibraries, extractedPaths());
        }
    }

    private static Set<Path> extractedPaths() throws Exception {
        try (var files = Files.list(Path.of(System.getProperty("java.io.tmpdir")))) {
            return files.filter(path -> path.getFileName().toString().startsWith("pacos-plugin-libs-"))
                    .collect(java.util.stream.Collectors.toSet());
        }
    }

    private static void await(Path marker, java.util.concurrent.Future<Boolean> start) throws Exception {
        long deadline = System.nanoTime() + Duration.ofSeconds(30).toNanos();
        while (!Files.exists(marker) && !start.isDone() && System.nanoTime() < deadline) Thread.sleep(10);
        assertTrue(Files.exists(marker), "Spring bean initialization was not reached");
    }

    private static GenericWebApplicationContext host() {
        var host = new GenericWebApplicationContext();
        var servlet = new MockServletContext();
        host.setServletContext(servlet);
        host.getEnvironment().setActiveProfiles("prod");
        host.refresh();
        servlet.setAttribute(WebApplicationContext.ROOT_WEB_APPLICATION_CONTEXT_ATTRIBUTE, host);
        return host;
    }

    private static void writeV2(Path archive) throws Exception {
        List<String> libraries = new ArrayList<>();
        List<Map.Entry<String, byte[]>> entries = new ArrayList<>();
        try (JarFile bundle = new JarFile(Path.of(System.getProperty("pacos.test.v2.bundle.jar")).toFile())) {
            for (var entry : bundle.stream().filter(e -> e.getName().startsWith("META-INF/pacos/lib/")
                    && e.getName().endsWith(".jar")).toList()) {
                String name = entry.getName();
                if (List.of("/spring-core-", "/spring-context-", "/spring-beans-", "/spring-aop-",
                        "/spring-expression-", "/spring-web-", "/spring-webmvc-").stream()
                        .noneMatch(name::contains)) continue;
                byte[] bytes = bundle.getInputStream(entry).readAllBytes();
                entries.add(Map.entry(name, bytes));
                String digest = java.util.HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
                libraries.add("{\"gav\":\"test:lib" + libraries.size() + ":1\",\"path\":\"" + name
                        + "\",\"sha256\":\"" + digest + "\"}");
            }
        }
        for (String type : List.of("org.apache.commons.logging.LogFactory", "org.jspecify.annotations.Nullable",
                "com.fasterxml.jackson.annotation.JsonView",
                "io.micrometer.observation.transport.RequestReplyReceiverContext")) {
            Path dependency = Path.of(Class.forName(type).getProtectionDomain().getCodeSource().getLocation().toURI());
            byte[] bytes = Files.readAllBytes(dependency);
            String name = "META-INF/pacos/lib/" + dependency.getFileName();
            entries.add(Map.entry(name, bytes));
            libraries.add("{\"gav\":\"test:extra" + libraries.size() + ":1\",\"path\":\"" + name
                    + "\",\"sha256\":\"" + java.util.HexFormat.of().formatHex(
                            MessageDigest.getInstance("SHA-256").digest(bytes)) + "\"}");
        }
        String descriptor = "{\"formatVersion\":2,\"libraries\":[" + String.join(",", libraries)
                + "],\"sharedContracts\":[]}";
        try (JarOutputStream out = new JarOutputStream(Files.newOutputStream(archive))) {
            add(out, "META-INF/pacos/plugin-classpath.json", descriptor.getBytes(StandardCharsets.UTF_8));
            String probe = V2InitializationProbe.class.getName().replace('.', '/') + ".class";
            int slash = probe.indexOf('/');
            while (slash >= 0) {
                out.putNextEntry(new JarEntry(probe.substring(0, slash + 1)));
                out.closeEntry();
                slash = probe.indexOf('/', slash + 1);
            }
            add(out, probe, V2InitializationProbe.class.getResourceAsStream("/" + probe).readAllBytes());
            for (var entry : entries) add(out, entry.getKey(), entry.getValue());
        }
    }

    private static void add(JarOutputStream out, String name, byte[] bytes) throws Exception {
        out.putNextEntry(new JarEntry(name));
        out.write(bytes);
        out.closeEntry();
    }

    private static void set(String key, String value) {
        if (value == null) System.clearProperty(key); else System.setProperty(key, value);
    }
}
