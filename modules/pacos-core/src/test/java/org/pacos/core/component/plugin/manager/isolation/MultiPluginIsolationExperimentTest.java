package org.pacos.core.component.plugin.manager.isolation;

import java.io.IOException;
import java.lang.ref.WeakReference;
import java.lang.reflect.Proxy;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.sql.DriverManager;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Enumeration;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import jakarta.servlet.ServletConfig;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.hsqldb.jdbc.JDBCDriver;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.io.TempDir;
import org.pacos.base.component.tab.TabSheetStateStore;
import org.pacos.base.component.workbench.WorkbenchStateStore;
import org.pacos.base.credential.CredentialService;
import org.pacos.base.security.SecretEncryptionService;
import org.pacos.base.utils.ObjectMapperUtils;
import org.pacos.base.variable.VariableProcessor;
import org.pacos.base.window.DesktopWindow;
import org.pacos.base.window.config.WindowConfig;
import org.pacos.core.component.plugin.manager.runtime.PluginClassLoader;
import org.pacos.core.component.plugin.manager.runtime.PluginClassLoadingPolicy;
import org.pacos.core.component.plugin.manager.runtime.PluginExtensions;
import org.pacos.core.component.tabsheet.service.PluginTabSheetStateStore;
import org.pacos.core.component.variable.service.ProcessVariable;
import org.pacos.core.component.workbench.service.PluginWorkbenchStateStore;
import org.pacos.test.fixture.artifact.ArtifactLifecycleFixture;
import org.springframework.mock.web.MockServletConfig;
import org.springframework.mock.web.MockServletContext;
import tools.jackson.core.json.JsonFactory;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.dataformat.xml.XmlMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

@EnabledIfSystemProperty(named = "pacos.test.pluginIsolation.jar", matches = ".+")
// The bounded GC polling loop verifies classloader reclamation rather than assuming a fixed completion time.
@SuppressWarnings("java:S2925")
class MultiPluginIsolationExperimentTest {

    @TempDir
    Path tempDir;

    @Test
    void whenRestartPluginArtifactFourTimesThenClassLoadersBecomeCollectible() throws Exception {
        String plugin = System.getProperty("pacos.test.pluginIsolation.name");
        assertTrue(plugin != null && plugin.matches("[a-z][a-z0-9]*"), "Expected plugin package name");
        Path artifact = Path.of(System.getProperty("pacos.test.pluginIsolation.jar")).toAbsolutePath();
        assertTrue(Files.isRegularFile(artifact));
        URL[] urls = archive(plugin, artifact, tempDir.resolve("fixture.jar"));
        Path workingDir = Files.createDirectory(tempDir.resolve("working"));
        Class.forName(JDBCDriver.class.getName(), true, getClass().getClassLoader());
        assertTrue(hostDriverRegistered());
        String originalDir = System.getProperty("workingDir");
        System.setProperty("workingDir", workingDir.toString());
        try {
            List<WeakReference<ClassLoader>> references = new ArrayList<>();
            String expected = null;
            for (int cycle = 1; cycle <= 4; cycle++) {
                var result = runCycle(plugin, cycle, urls, workingDir);
                if (expected == null) {
                    expected = result.inventory();
                } else {
                    assertEquals(expected, result.inventory());
                }
                references.add(result.loader());
            }
            verifyCollected(plugin, references);
        } finally {
            if (originalDir == null) {
                System.clearProperty("workingDir");
            } else {
                System.setProperty("workingDir", originalDir);
            }
        }
    }

    static URL[] archive(String plugin, Path artifact, Path fixture) throws Exception {
        String hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(artifact)));
        System.out.println("ARTIFACT " + plugin + " SHA-256=" + hash);
        if (Boolean.getBoolean("pacos.test.pluginIsolation.bundledDependencies")) {
            if (!Boolean.getBoolean("pacos.test.pluginIsolation.productionPolicy")) {
                throw new IllegalArgumentException("Bundled libraries require the production policy");
            }
            return PluginArtifactArchive.createBundled(fixture, artifact,
                    ArtifactLifecycleFixture.class, ArtifactLifecycleFixture.MvcConfiguration.class);
        }
        URL[] urls = PluginArtifactArchive.create(fixture, artifact, true,
                ArtifactLifecycleFixture.class, ArtifactLifecycleFixture.MvcConfiguration.class);
        if (privateMapper(plugin)) {
            var dependencies = new LinkedHashSet<>(Arrays.asList(urls));
            for (Class<?> type : List.of(JsonFactory.class, ObjectMapper.class, XmlMapper.class)) {
                dependencies.add(type.getProtectionDomain().getCodeSource().getLocation());
            }
            urls = dependencies.toArray(URL[]::new);
        }
        return urls;
    }

    private CycleResult runCycle(String plugin, int cycle, URL[] urls, Path workingDir) throws Exception {
        try (var activation = open(plugin, cycle, urls, workingDir)) {
            String inventory = activation.inspect();
            System.out.println("CYCLE " + plugin + " " + cycle + " " + inventory);
            activation.prepareShutdown();
            return new CycleResult(activation.reference(), inventory);
        }
    }

    // Ownership transfers to Activation on success; close here only when construction fails.
    @SuppressWarnings("java:S2093")
    static Activation open(String plugin, int cycle, URL[] urls, Path workingDir) throws Exception {
        Class.forName(JDBCDriver.class.getName(), true, MultiPluginIsolationExperimentTest.class.getClassLoader());
        assertTrue(hostDriverRegistered());
        Set<String> packages = new HashSet<>(Set.of("org.pacos.plugin." + plugin + ".",
                ArtifactLifecycleFixture.class.getPackageName() + ".", "org.springframework.",
                "org.aopalliance.", "org.flywaydb.", "org.hsqldb.", "com.zaxxer.hikari.",
                "com.fasterxml.jackson.core.", "com.fasterxml.jackson.databind.",
                "com.fasterxml.jackson.dataformat.", "com.fasterxml.jackson.datatype."));
        if (plugin.equals("apinity")) {
            packages.add("io.swagger.");
        }
        if (privateMapper(plugin)) {
            packages.addAll(Set.of("tools.jackson.", ObjectMapperUtils.class.getName()));
        }
        URLClassLoader loader = createLoader(plugin, cycle, urls, packages);
        var thread = Thread.currentThread();
        var original = thread.getContextClassLoader();
        thread.setContextClassLoader(loader);
        try {
            Class<?> type = loader.loadClass(ArtifactLifecycleFixture.class.getName());
            assertSame(loader, type.getClassLoader());
            if (privateMapper(plugin)) {
                assertSame(loader, loader.loadClass(ObjectMapperUtils.class.getName()).getClassLoader());
                assertSame(loader, loader.loadClass(ObjectMapper.class.getName()).getClassLoader());
            }
            var config = new MockServletConfig(new MockServletContext(), plugin + "-isolation");
            var runtime = (ArtifactLifecycleProbe) type
                    .getConstructor(ServletConfig.class, String.class, Path.class, Map.class)
                    .newInstance(config, plugin, workingDir, services(plugin));
            return new Activation(loader, runtime);
        } catch (Exception | Error failure) {
            try {
                loader.close();
            } catch (Exception cleanupFailure) {
                failure.addSuppressed(cleanupFailure);
            }
            throw failure;
        } finally {
            thread.setContextClassLoader(original);
        }
    }

    private static URLClassLoader createLoader(String plugin, int cycle, URL[] urls, Set<String> packages) throws Exception {
        ClassLoader parent = MultiPluginIsolationExperimentTest.class.getClassLoader();
        if (!Boolean.getBoolean("pacos.test.pluginIsolation.productionPolicy")) {
            return new SelectivePluginClassLoader(plugin + "-artifact-" + cycle, urls, parent, packages,
                    Set.of("META-INF/spring.", "META-INF/spring/", "db/migration/" + plugin + "/",
                            plugin + "-module.properties"));
        }
        if (privateMapper(plugin)) {
            throw new IllegalArgumentException("The private mapper diagnostic is not a production policy");
        }
        var fixtureParent = new FixtureFilteringParent(parent);
        if (Boolean.getBoolean("pacos.test.pluginIsolation.bundledDependencies")) {
            return PluginClassLoader.openBundled(Path.of(urls[1].toURI()), fixtureParent, plugin, urls[0]);
        }
        return new PluginClassLoader(urls, fixtureParent, PluginClassLoadingPolicy.isolated(plugin));
    }

    private static final class FixtureFilteringParent extends ClassLoader {

        private static final String FIXTURE_PACKAGE = ArtifactLifecycleFixture.class.getPackageName() + ".";
        private static final String FIXTURE_RESOURCE = FIXTURE_PACKAGE.replace('.', '/');

        private FixtureFilteringParent(ClassLoader parent) {
            super(parent);
        }

        @Override
        protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
            if (name.startsWith(FIXTURE_PACKAGE)) {
                throw new ClassNotFoundException(name);
            }
            return super.loadClass(name, resolve);
        }

        @Override
        public URL getResource(String name) {
            return name.startsWith(FIXTURE_RESOURCE) ? null : super.getResource(name);
        }

        @Override
        public Enumeration<URL> getResources(String name) throws IOException {
            return name.startsWith(FIXTURE_RESOURCE) ? Collections.emptyEnumeration() : super.getResources(name);
        }
    }

    static final class Activation implements AutoCloseable {

        private URLClassLoader loader;
        private ArtifactLifecycleProbe runtime;

        private Activation(URLClassLoader loader, ArtifactLifecycleProbe runtime) {
            this.loader = loader;
            this.runtime = runtime;
        }

        String inspect() throws Exception {
            return scoped(runtime::inspect);
        }

        void prepareShutdown() {
            scoped(() -> {
                runtime.prepareShutdown();
                return null;
            });
        }

        WeakReference<ClassLoader> reference() {
            return new WeakReference<>(loader);
        }

        PluginExtensions discoverExtensions() {
            return scoped(runtime::discoverExtensions);
        }

        <T extends WindowConfig> T resolveWindowConfig(Class<T> type) {
            return scoped(() -> runtime.resolveWindowConfig(type));
        }

        DesktopWindow createWindow(WindowConfig config) {
            return scoped(() -> runtime.createWindow(config));
        }

        boolean httpConfigured() {
            return scoped(runtime::httpConfigured);
        }

        boolean exposesDocumentation(String path) {
            return scoped(() -> runtime.exposesDocumentation(path));
        }

        boolean dispatch(HttpServletRequest request, HttpServletResponse response) throws Exception {
            return scoped(() -> runtime.dispatch(request, response));
        }

        String resources() {
            return scoped(runtime::resources);
        }

        long threadCount() {
            return Thread.getAllStackTraces().keySet().stream()
                    .filter(thread -> thread.getContextClassLoader() == loader).count();
        }

        @Override
        public void close() throws Exception {
            if (runtime == null) {
                return;
            }
            try {
                scoped(() -> {
                    runtime.close();
                    return null;
                });
            } finally {
                runtime = null;
                try {
                    loader.close();
                } finally {
                    loader = null;
                    assertTrue(hostDriverRegistered(), "Host JDBC driver must remain registered");
                }
            }
        }

        private <T, E extends Exception> T scoped(ScopedCall<T, E> action) throws E {
            Thread thread = Thread.currentThread();
            ClassLoader original = thread.getContextClassLoader();
            thread.setContextClassLoader(loader);
            try {
                return action.call();
            } finally {
                thread.setContextClassLoader(original);
            }
        }
    }

    @FunctionalInterface
    private interface ScopedCall<T, E extends Exception> {
        T call() throws E;
    }

    private static boolean privateMapper(String plugin) {
        return plugin.equals("apinity")
                && Boolean.parseBoolean(System.getProperty("pacos.test.pluginIsolation.privateMapper", "true"));
    }

    private static Map<Class<?>, Object> services(String plugin) {
        return Map.of(TabSheetStateStore.class, new PluginTabSheetStateStore(emptyService(TabSheetStateStore.class), plugin),
                WorkbenchStateStore.class, new PluginWorkbenchStateStore(emptyService(WorkbenchStateStore.class), plugin),
                CredentialService.class, emptyService(CredentialService.class),
                VariableProcessor.class, new ProcessVariable(),
                SecretEncryptionService.class, emptyService(SecretEncryptionService.class));
    }

    private static <T> T emptyService(Class<T> type) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, (proxy, method, args) -> {
            if (method.getReturnType() == Optional.class) {
                return Optional.empty();
            }
            if (method.getReturnType() == List.class) {
                return List.of();
            }
            if (method.getName().equals("toString")) {
                return "Empty host service " + type.getSimpleName();
            }
            if (method.getName().equals("hashCode")) {
                return System.identityHashCode(proxy);
            }
            if (method.getName().equals("equals")) {
                return proxy == args[0];
            }
            throw new UnsupportedOperationException("No fixture implementation for " + method.getName());
        }));
    }

    private static boolean hostDriverRegistered() {
        return DriverManager.drivers().anyMatch(driver -> driver.getClass() == JDBCDriver.class);
    }

    static void verifyCollected(String plugin, List<WeakReference<ClassLoader>> references) throws Exception {
        long deadline = System.nanoTime() + Duration.ofSeconds(30).toNanos();
        while (references.stream().anyMatch(reference -> !reference.refersTo(null)) && System.nanoTime() < deadline) {
            System.gc();
            Thread.sleep(100);
        }
        var result = ClassLoaderRetentionDiagnostics.capture(plugin + "-artifact-isolation", List.of(), references);
        System.out.println(result.summary());
        if (!result.privateCycles().isEmpty()) {
            ClassLoaderRetentionDiagnostics.dumpOnFailure(plugin + "-artifact-isolation");
        }
        assertTrue(result.privateCycles().isEmpty(), result.summary());
    }

    private record CycleResult(WeakReference<ClassLoader> loader, String inventory) {
    }
}
