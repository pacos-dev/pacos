package org.pacos.core.component.plugin.manager;

import java.lang.ref.WeakReference;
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
import org.pacos.core.component.plugin.manager.runtime.PluginRuntimeFormat;
import org.pacos.core.component.plugin.manager.type.PluginStatusEnum;
import org.pacos.core.component.plugin.repository.PacosPluginRepository;
import org.pacos.core.component.plugin.service.PluginService;
import org.pacos.plugin.alpha.config.AlphaProbe;
import org.pacos.plugin.bravo.config.BravoProbe;
import org.pacos.plugin.charlie.config.CharlieProbe;
import org.pacos.plugin.probe.config.V2InitializationProbe;
import org.springdoc.core.properties.SwaggerUiConfigProperties;
import org.springframework.mock.web.MockServletContext;
import org.springframework.pacostest.VersionLibrary;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.context.support.GenericWebApplicationContext;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerAdapter;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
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

    // The assertions cover one complete lifecycle, including failed startup, rollback and restart.
    @SuppressWarnings("java:S5961")
    @Test void whenCallStartWithPrivateSpringFailureThenReleaseAndRestartSameV2Plugin() throws Exception {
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
        writeV2(archive, false);
        assertTrue(Files.exists(archive));
        try (GenericWebApplicationContext host = host(); var worker = Executors.newSingleThreadExecutor()) {
            PluginState state = new PluginState();
            PluginLifecycle lifecycle = new PluginLifecycle(
                    new SwaggerUIConfigReload(new SwaggerUiConfigProperties(), state), host, state);
            PluginManager manager = new PluginManager(new PluginService(mock(PacosPluginRepository.class), state),
                    state, lifecycle);
            manager.initializePluginsOnApplicationReadyEvent();
            manager.addPlugin(plugin);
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
            Path failedExtraction;
            try {
                await(marker, start);
                assertEquals("spring-bean-initialization", Files.readString(marker));
                assertEquals(PluginStatusEnum.INITIALIZATION, state.getState(plugin));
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
                failedExtraction = extractionDirectory(pluginLoader);
                assertTrue(Files.isDirectory(failedExtraction));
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
            assertTrue(Files.notExists(failedExtraction));
            assertTrue(PluginResource.getAllWindowConfig().isEmpty());
            assertTrue(PluginResource.loadHttpEndpointForPluginName("probe").isEmpty());
            assertTrue(host.isActive());
            System.clearProperty("pacos.test.v2.signal");
            for (int cycle = 0; cycle < 4; cycle++) {
                assertTrue(manager.startPlugin(plugin).join());
                assertEquals(PluginStatusEnum.ON, state.getState(plugin));
                assertFalse(PluginResource.loadHttpEndpointForPluginName("probe").isEmpty());
                Path extraction = extractionDirectory(runtimeLoader(plugin));
                assertTrue(manager.stopPlugin(plugin).join());
                assertEquals(PluginStatusEnum.OFF, state.getState(plugin));
                assertTrue(PluginResource.loadHttpEndpointForPluginName("probe").isEmpty());
                assertTrue(Files.notExists(extraction));
            }
        }
    }

    @SuppressWarnings("java:S2925")
    @Test
    void whenCallStopV2PluginThenInvokeAnnotatedLifecycleCallbacks() throws Exception {
        previousDir = System.getProperty("workingDir");
        System.setProperty("workingDir", temp.toString());
        WeakReference<ClassLoader> retired = runAnnotatedLifecycle();
        for (int attempt = 0; attempt < 30 && retired.get() != null; attempt++) {
            System.gc();
            Thread.sleep(100);
        }
        assertNull(retired.get());
    }

    private WeakReference<ClassLoader> runAnnotatedLifecycle() throws Exception {
        PluginDTO plugin = plugin("charlie");
        writeMinimal(new PluginJar(plugin).getLibPath(), CharlieProbe.class, true, true);
        try (GenericWebApplicationContext host = host()) {
            PluginState state = new PluginState();
            PluginLifecycle lifecycle = new PluginLifecycle(
                    new SwaggerUIConfigReload(new SwaggerUiConfigProperties(), state), host, state);
            PluginManager manager = new PluginManager(new PluginService(mock(PacosPluginRepository.class), state),
                    state, lifecycle);
            manager.initializePluginsOnApplicationReadyEvent();
            installHostIndex(lifecycle);
            manager.addPlugin(plugin);
            WeakReference<ClassLoader> retired;
            try {
                assertTrue(manager.startPlugin(plugin).join());
                retired = new WeakReference<>(runtimeLoader(plugin));
                assertTrue(Thread.getAllStackTraces().keySet().stream()
                        .anyMatch(thread -> thread.getName().equals("v2-destroy-probe")));
            } finally {
                assertTrue(manager.stopPlugin(plugin).join());
            }
            for (Thread thread : Thread.getAllStackTraces().keySet()) {
                if (thread.getName().equals("v2-destroy-probe")) {
                    thread.join(2000);
                    assertFalse(thread.isAlive());
                }
            }
            lifecycle.onPlatformClosing(new org.springframework.context.event.ContextClosedEvent(host));
            return retired;
        }
    }

    @Test void whenCallStartThreeFormatsThenRunAndStopEachIndependently() throws Exception {
        previousDir = System.getProperty("workingDir");
        System.setProperty("workingDir", temp.toString());
        PluginDTO legacy = plugin("alpha");
        PluginDTO v1 = plugin("bravo");
        PluginDTO v2 = plugin("charlie");
        writeMinimal(new PluginJar(legacy).getLibPath(), AlphaProbe.class, false, false);
        writeMinimal(new PluginJar(v1).getLibPath(), BravoProbe.class, true, false);
        writeMinimal(new PluginJar(v2).getLibPath(), CharlieProbe.class, true, true);
        assertEquals(PluginRuntimeFormat.LEGACY, PluginRuntimeFormat.detect(new PluginJar(legacy), "alpha"));
        assertEquals(PluginRuntimeFormat.ISOLATED_V1, PluginRuntimeFormat.detect(new PluginJar(v1), "bravo"));
        assertEquals(PluginRuntimeFormat.ISOLATED_V2, PluginRuntimeFormat.detect(new PluginJar(v2), "charlie"));
        try (GenericWebApplicationContext host = host()) {
            PluginState state = new PluginState();
            PluginLifecycle lifecycle = new PluginLifecycle(
                    new SwaggerUIConfigReload(new SwaggerUiConfigProperties(), state), host, state);
            PluginManager manager = new PluginManager(new PluginService(mock(PacosPluginRepository.class), state),
                    state, lifecycle);
            manager.initializePluginsOnApplicationReadyEvent();
            installHostIndex(lifecycle);
            for (PluginDTO plugin : List.of(legacy, v1, v2)) {
                manager.addPlugin(plugin);
                assertTrue(manager.startPlugin(plugin).join(), plugin.getArtifactName());
            }
            for (PluginDTO plugin : List.of(legacy, v1, v2)) {
                assertEquals(PluginStatusEnum.ON, state.getState(plugin));
                assertEquals(1, resource().get(plugin).getRequestHandlers().size(), plugin.getArtifactName());
            }
            List<Path> extractions = List.of(extractionDirectory(runtimeLoader(v1)), extractionDirectory(runtimeLoader(v2)));
            for (PluginDTO stopped : List.of(legacy, v1, v2)) {
                assertTrue(manager.stopPlugin(stopped).join());
                assertEquals(PluginStatusEnum.OFF, state.getState(stopped));
                assertNull(resource().get(stopped));
                for (PluginDTO remaining : List.of(legacy, v1, v2)) {
                    if (state.getState(remaining) == PluginStatusEnum.ON) {
                        assertEquals(1, resource().get(remaining).getRequestHandlers().size());
                    }
                }
            }
            assertTrue(extractions.stream().allMatch(Files::notExists));
        }
    }

    // Garbage collection is asynchronous and does not expose a deterministic
    // completion signal. Bounded polling is required to observe classloader reclamation.
    @SuppressWarnings("java:S2925")
    @Test void whenCallStartTwoV2SpringContextsThenKeepVersionsSeparateAndReleaseLoaders() throws Exception {
        previousDir = System.getProperty("workingDir");
        System.setProperty("workingDir", temp.toString());
        List<WeakReference<ClassLoader>> retired = runTwoV2Activations();
        for (int attempt = 0; attempt < 30 && retired.stream().anyMatch(ref -> ref.get() != null); attempt++) {
            System.gc();
            Thread.sleep(100);
        }
        assertEquals(0, retired.stream().filter(ref -> ref.get() != null).count());
    }

    private List<WeakReference<ClassLoader>> runTwoV2Activations() throws Exception {
        PluginDTO first = plugin("alpha");
        PluginDTO second = plugin("bravo");
        writeVersionedV2(new PluginJar(first).getLibPath(), AlphaProbe.class, "1.0");
        writeVersionedV2(new PluginJar(second).getLibPath(), BravoProbe.class, "2.0");
        List<WeakReference<ClassLoader>> retired = new ArrayList<>();
        try (GenericWebApplicationContext host = host()) {
            PluginState state = new PluginState();
            PluginLifecycle lifecycle = new PluginLifecycle(
                    new SwaggerUIConfigReload(new SwaggerUiConfigProperties(), state), host, state);
            PluginManager manager = new PluginManager(new PluginService(mock(PacosPluginRepository.class), state),
                    state, lifecycle);
            manager.initializePluginsOnApplicationReadyEvent();
            installHostIndex(lifecycle);
            manager.addPlugin(first);
            manager.addPlugin(second);
            assertTrue(manager.startPlugin(first).join());
            assertTrue(manager.startPlugin(second).join());
            assertEquals(PluginStatusEnum.ON, state.getState(first));
            assertEquals(PluginStatusEnum.ON, state.getState(second));
            Object firstBean = versionBean(first);
            Object secondBean = versionBean(second);
            ClassLoader firstLoader = firstBean.getClass().getClassLoader();
            ClassLoader secondLoader = secondBean.getClass().getClassLoader();
            assertNotSame(firstLoader, secondLoader);
            assertEquals("1.0:1:true", firstBean.getClass().getMethod("invoke").invoke(firstBean));
            assertEquals("2.0:1:true", secondBean.getClass().getMethod("invoke").invoke(secondBean));
            assertEquals("1.0:2:true", firstBean.getClass().getMethod("invoke").invoke(firstBean));
            assertSame(com.vaadin.flow.server.RequestHandler.class,
                    resource().get(first).getRequestHandlers().iterator().next().getClass().getInterfaces()[0]);
            Path firstExtraction = extractionDirectory(firstLoader);
            Path secondExtraction = extractionDirectory(secondLoader);
            assertTrue(!firstExtraction.equals(secondExtraction)
                    && Files.isDirectory(firstExtraction) && Files.isDirectory(secondExtraction));
            retired.add(new WeakReference<>(firstLoader));
            retired.add(new WeakReference<>(secondLoader));
            firstBean = null;
            firstLoader = null;
            assertTrue(manager.stopPlugin(first).join());
            assertEquals(PluginStatusEnum.ON, state.getState(second));
            assertEquals("2.0:2:true", secondBean.getClass().getMethod("invoke").invoke(secondBean));
            assertEquals(1, resource().get(second).getRequestHandlers().size());
            assertTrue(Files.notExists(firstExtraction) && Files.isDirectory(secondExtraction));
            secondBean = null;
            secondLoader = null;
            assertTrue(manager.stopPlugin(second).join());
            assertTrue(Files.notExists(secondExtraction));
            assertNull(resource().get(first));
            assertNull(resource().get(second));
        }
        return retired;
    }

    private static Object versionBean(PluginDTO plugin) {
        Object runtime = ReflectionTestUtils.getField(resource().get(plugin), "runtime");
        Object delegate = ReflectionTestUtils.getField(runtime, "delegate");
        Object context = ReflectionTestUtils.getField(delegate, "context");
        try {
            return context.getClass().getMethod("getBean", String.class).invoke(context, "versionProbe");
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException(failure);
        }
    }

    private static void writeVersionedV2(Path archive, Class<?> configuration, String version) throws Exception {
        Files.createDirectories(archive.getParent());
        Path source = Files.createTempFile("pacos-spring-libraries", ".jar");
        writeV2(source, false);
        byte[] privateJar;
        try (var bytes = new java.io.ByteArrayOutputStream(); JarOutputStream out = new JarOutputStream(bytes)) {
            String name = VersionLibrary.class.getName().replace('.', '/') + ".class";
            add(out, name, VersionLibrary.class.getResourceAsStream("/" + name).readAllBytes());
            add(out, "private-version.txt", version.getBytes(StandardCharsets.UTF_8));
            out.finish();
            privateJar = bytes.toByteArray();
        }
        String hash = java.util.HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(privateJar));
        try (JarFile bundle = new JarFile(source.toFile());
             JarOutputStream out = new JarOutputStream(Files.newOutputStream(archive))) {
            String descriptor = new String(bundle.getInputStream(bundle.getJarEntry(
                    "META-INF/pacos/plugin-classpath.json")).readAllBytes(), StandardCharsets.UTF_8);
            descriptor = descriptor.replace("\"libraries\":[]",
                    "\"libraries\":[{\"gav\":\"test:version:" + version
                            + "\",\"path\":\"META-INF/pacos/lib/version.jar\",\"sha256\":\""
                            + hash + "\"}]");
            add(out, "META-INF/pacos/plugin-classpath.json", descriptor.getBytes(StandardCharsets.UTF_8));
            for (var entry : bundle.stream().filter(e -> !e.isDirectory()
                    && !e.getName().equals("META-INF/pacos/plugin-classpath.json")).toList()) {
                add(out, entry.getName(), bundle.getInputStream(entry).readAllBytes());
            }
            add(out, "META-INF/pacos/lib/version.jar", privateJar);
            String name = configuration.getName().replace('.', '/') + ".class";
            for (int slash = name.indexOf('/'); slash >= 0; slash = name.indexOf('/', slash + 1)) {
                out.putNextEntry(new JarEntry(name.substring(0, slash + 1)));
                out.closeEntry();
            }
            add(out, name, configuration.getResourceAsStream("/" + name).readAllBytes());
        } finally {
            Files.deleteIfExists(source);
        }
    }

    @Test
    @EnabledIfSystemProperty(named = "pacos.test.v2.ai.jar", matches = ".+")
    void whenCallUninstallAiThenClosePoolAndRemoveIsolatedResources() throws Exception {
        previousDir = System.getProperty("workingDir");
        System.setProperty("workingDir", temp.toString());
        PluginDTO plugin = plugin("ai");
        plugin.setVersion("0.1.0-SNAPSHOT");
        Path archive = new PluginJar(plugin).getLibPath();
        Files.createDirectories(archive.getParent());
        Files.copy(Path.of(System.getProperty("pacos.test.v2.ai.jar")), archive);
        try (GenericWebApplicationContext host = host()) {
            PluginState state = new PluginState();
            PluginLifecycle lifecycle = new PluginLifecycle(
                    new SwaggerUIConfigReload(new SwaggerUiConfigProperties(), state), host, state);
            PluginManager manager = new PluginManager(new PluginService(mock(PacosPluginRepository.class), state),
                    state, lifecycle);
            manager.initializePluginsOnApplicationReadyEvent();
            installHostIndex(lifecycle);
            manager.addPlugin(plugin);
            assertTrue(manager.startPlugin(plugin).join());
            assertEquals(1, resource().get(plugin).getSettingsTab().size());
            assertEquals(1, PluginResource.getAllWindowConfig().size());
            Path extraction = extractionDirectory(runtimeLoader(plugin));
            Object runtime = ReflectionTestUtils.getField(resource().get(plugin), "runtime");
            Object delegate = ReflectionTestUtils.getField(runtime, "delegate");
            Object context = ReflectionTestUtils.getField(delegate, "context");
            Object pool = context.getClass().getMethod("getBean", String.class).invoke(context, "aiDataSource");
            assertEquals(false, pool.getClass().getMethod("isClosed").invoke(pool));
            manager.uninstallPlugin(plugin).join();
            assertEquals(true, pool.getClass().getMethod("isClosed").invoke(pool));
            assertNull(resource().get(plugin));
            assertTrue(PluginResource.getAllWindowConfig().isEmpty());
            assertTrue(Files.notExists(extraction));
            assertTrue(Files.exists(temp.resolve("module/ai/db/ai.db.properties")));
        }
    }

    private static PluginDTO plugin(String name) {
        PluginDTO plugin = new PluginDTO();
        plugin.setGroupId("org.pacos.plugin");
        plugin.setArtifactName(name);
        plugin.setVersion("1.0");
        return plugin;
    }

    @Test @EnabledIfSystemProperty(named = "pacos.test.v2.generated.jar", matches = ".+")
    void whenCallStartGeneratedV2ArtifactThenUsePrivateLibraryAndReleaseResources() throws Exception {
        previousDir = System.getProperty("workingDir");
        System.setProperty("workingDir", temp.toString());
        Path generated = Path.of(System.getProperty("pacos.test.v2.generated.jar"));
        PluginDTO plugin = plugin("generated");
        Path installed = new PluginJar(plugin).getLibPath();
        Files.createDirectories(installed.getParent());
        Files.copy(generated, installed);
        try (var prepared = org.pacos.core.component.plugin.manager.runtime.PluginArtifactStructuralValidator
                .prepare(installed, temp)) {
            assertEquals(2, prepared.descriptor().formatVersion());
            assertTrue(prepared.descriptor().libraries().stream()
                    .anyMatch(library -> library.gav().equals("org.apache.commons:commons-lang3:3.17.0")));
        }
        try (GenericWebApplicationContext host = host()) {
            PluginState state = new PluginState();
            PluginLifecycle lifecycle = new PluginLifecycle(
                    new SwaggerUIConfigReload(new SwaggerUiConfigProperties(), state), host, state);
            PluginManager manager = new PluginManager(new PluginService(mock(PacosPluginRepository.class), state),
                    state, lifecycle);
            manager.initializePluginsOnApplicationReadyEvent();
            installHostIndex(lifecycle);
            manager.addPlugin(plugin);
            assertTrue(manager.startPlugin(plugin).join());
            assertEquals(PluginStatusEnum.ON, state.getState(plugin));
            assertEquals(1, resource().get(plugin).getRequestHandlers().size());
            var handler = resource().get(plugin).getRequestHandlers().iterator().next();
            assertInstanceOf(PluginClassLoader.class, handler.getClass().getClassLoader());
            Path extraction = extractionDirectory(handler.getClass().getClassLoader());
            assertTrue(manager.stopPlugin(plugin).join());
            assertEquals(PluginStatusEnum.OFF, state.getState(plugin));
            assertNull(resource().get(plugin));
            assertTrue(Files.notExists(extraction));
        }
    }

    @Test @EnabledIfSystemProperty(named = "pacos.test.v2.mockserver.jar", matches = ".+")
    void whenCallStartPackagedMockServerThenActivateAndReleaseResources() throws Exception {
        previousDir = System.getProperty("workingDir");
        System.setProperty("workingDir", temp.toString());
        Path source = Path.of(System.getProperty("pacos.test.v2.mockserver.jar"));
        PluginDTO plugin = plugin("mockserver");
        try (JarFile jar = new JarFile(source.toFile())) {
            plugin.setVersion(jar.getManifest().getMainAttributes().getValue("Implementation-Version"));
        }
        Path installed = new PluginJar(plugin).getLibPath();
        Files.createDirectories(installed.getParent());
        Files.copy(source, installed);
        try (GenericWebApplicationContext host = host()) {
            PluginState state = new PluginState();
            PluginLifecycle lifecycle = new PluginLifecycle(
                    new SwaggerUIConfigReload(new SwaggerUiConfigProperties(), state), host, state);
            PluginManager manager = new PluginManager(new PluginService(mock(PacosPluginRepository.class), state),
                    state, lifecycle);
            manager.initializePluginsOnApplicationReadyEvent();
            installHostIndex(lifecycle);
            manager.addPlugin(plugin);
            try {
                for (int cycle = 0; cycle < 4; cycle++) {
                    assertTrue(manager.startPlugin(plugin).join());
                    assertEquals(PluginStatusEnum.ON, state.getState(plugin));
                    ClassLoader loader = runtimeLoader(plugin);
                    Path extraction = extractionDirectory(loader);
                    assertTrue(Files.isDirectory(extraction));
                    Thread thread = Thread.currentThread();
                    ClassLoader previous = thread.getContextClassLoader();
                    thread.setContextClassLoader(loader);
                    try {
                        Class<?> contextType = loader.loadClass("org.graalvm.polyglot.Context");
                        try (AutoCloseable context = (AutoCloseable) contextType.getMethod("create", String[].class)
                                .invoke(null, (Object) new String[]{"js"})) {
                            Object value = contextType.getMethod("eval", String.class, CharSequence.class)
                                    .invoke(context, "js", "6 * 7");
                            assertEquals(42, value.getClass().getMethod("asInt").invoke(value));
                        }
                        Class<?> configuration = loader.loadClass("com.github.tomakehurst.wiremock.core.WireMockConfiguration");
                        Object options = configuration.getMethod("options").invoke(null);
                        configuration.getMethod("dynamicPort").invoke(options);
                        Class<?> serverType = loader.loadClass("com.github.tomakehurst.wiremock.WireMockServer");
                        Object server = serverType.getConstructor(loader.loadClass("com.github.tomakehurst.wiremock.core.Options")).newInstance(options);
                        try {
                            serverType.getMethod("start").invoke(server);
                            int port = (int) serverType.getMethod("port").invoke(server);
                            try (var client = java.net.http.HttpClient.newHttpClient()) {
                            var response = client.send(
                                    java.net.http.HttpRequest.newBuilder(java.net.URI.create("http://127.0.0.1:" + port + "/__admin/mappings")).build(),
                                    java.net.http.HttpResponse.BodyHandlers.ofString());
                            assertEquals(200, response.statusCode());
                            }
                        } finally {
                            serverType.getMethod("stop").invoke(server);
                        }
                    } finally {
                        thread.setContextClassLoader(previous);
                    }
                    assertTrue(manager.stopPlugin(plugin).join());
                    assertEquals(PluginStatusEnum.OFF, state.getState(plugin));
                    assertNull(resource().get(plugin));
                    assertTrue(Files.notExists(extraction));
                }
            } finally {
                lifecycle.onPlatformClosing(new org.springframework.context.event.ContextClosedEvent(host));
            }
        }
    }

    private static PluginResource resource() {
        return (PluginResource) ReflectionTestUtils.getField(PluginResource.class, "pluginResource");
    }

    private static void installHostIndex(PluginLifecycle lifecycle) throws Exception {
        Object preparer = ReflectionTestUtils.getField(lifecycle, "isolatedV2Preparer");
        Path servlet = Path.of(System.getProperty("pacos.test.ideServletJar"));
        try (URLClassLoader loader = new URLClassLoader(new URL[]{servlet.toUri().toURL()},
                IsolatedV2LifecycleIntegrationTest.class.getClassLoader())) {
            Class<?> indexType = Class.forName("org.pacos.core.component.plugin.manager.runtime.HostContractRuntimeIndex");
            var create = indexType.getDeclaredMethod("create", ClassLoader.class);
            create.setAccessible(true);
            ReflectionTestUtils.setField(preparer, "host", create.invoke(null, loader));
        }
    }

    private static void writeMinimal(Path archive, Class<?> configuration, boolean spring, boolean v2) throws Exception {
        Files.createDirectories(archive.getParent());
        Path source = Files.createTempFile("pacos-spring-libraries", ".jar");
        if (spring) writeV2(source, !v2);
        try (JarOutputStream out = new JarOutputStream(Files.newOutputStream(archive))) {
            if (spring) {
                try (JarFile bundle = new JarFile(source.toFile())) {
                    for (var entry : bundle.stream().toList()) {
                        if (!v2 && entry.getName().equals("META-INF/pacos/plugin-classpath.json")) continue;
                        if (entry.isDirectory()) continue;
                        add(out, entry.getName(), bundle.getInputStream(entry).readAllBytes());
                    }
                }
                if (!v2 && configuration == BravoProbe.class) {
                    try (var bytes = new java.io.ByteArrayOutputStream();
                         JarOutputStream nested = new JarOutputStream(bytes)) {
                        String type = VersionLibrary.class.getName().replace('.', '/') + ".class";
                        add(nested, type, VersionLibrary.class.getResourceAsStream("/" + type).readAllBytes());
                        nested.finish();
                        add(out, "META-INF/pacos/lib/version.jar", bytes.toByteArray());
                    }
                }
            }
            String name = configuration.getName().replace('.', '/') + ".class";
            for (int slash = name.indexOf('/'); slash >= 0; slash = name.indexOf('/', slash + 1)) {
                out.putNextEntry(new JarEntry(name.substring(0, slash + 1)));
                out.closeEntry();
            }
            add(out, name, configuration.getResourceAsStream("/" + name).readAllBytes());
        } finally {
            Files.deleteIfExists(source);
        }
    }

    private static ClassLoader runtimeLoader(PluginDTO plugin) {
        Object runtime = ReflectionTestUtils.getField(resource().get(plugin), "runtime");
        return (ClassLoader) ReflectionTestUtils.getField(runtime, "loader");
    }

    private static Path extractionDirectory(Object loader) {
        Object prepared = ReflectionTestUtils.getField(loader, "preparedArtifact");
        Object libraries = ReflectionTestUtils.getField(prepared == null ? loader : prepared, "libraries");
        return (Path) ReflectionTestUtils.getField(libraries, "directory");
    }

    // The isolated probe signals entry through a marker file that this test polls until the deadline.
    @SuppressWarnings("java:S2925")
    private static void await(Path marker, java.util.concurrent.Future<Boolean> start) throws Exception {
        long deadline = System.nanoTime() + Duration.ofSeconds(30).toNanos();
        while (!Files.exists(marker) && !start.isDone() && System.nanoTime() < deadline) Thread.sleep(10);
        assertTrue(Files.exists(marker), "Spring bean initialization was not reached");
    }

    private static GenericWebApplicationContext host() {
        var host = new GenericWebApplicationContext();
        var servlet = new MockServletContext();
        host.setServletContext(servlet);
        host.registerBean(RequestMappingHandlerAdapter.class);
        host.registerBean(org.pacos.base.variable.VariableProcessor.class, () -> mock(org.pacos.base.variable.VariableProcessor.class));
        host.getEnvironment().setActiveProfiles("prod");
        host.refresh();
        servlet.setAttribute(WebApplicationContext.ROOT_WEB_APPLICATION_CONTEXT_ATTRIBUTE, host);
        return host;
    }

    private static void writeV2(Path archive, boolean bundleSpring) throws Exception {
        List<String> libraries = new ArrayList<>();
        List<Map.Entry<String, byte[]>> entries = new ArrayList<>();
        if (bundleSpring) try (JarFile bundle = new JarFile(Path.of(System.getProperty("pacos.test.v2.bundle.jar")).toFile())) {
            for (var entry : bundle.stream().filter(e -> (e.getName().startsWith("META-INF/pacos/lib/")
                    || e.getName().startsWith("BOOT-INF/lib/"))
                    && e.getName().endsWith(".jar")).toList()) {
                String name = "META-INF/pacos/lib/" + Path.of(entry.getName()).getFileName();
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
        if (bundleSpring) for (String type : List.of("org.apache.commons.logging.LogFactory", "org.jspecify.annotations.Nullable",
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
                + "]}";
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
