package org.pacos.core.component.plugin.manager.isolation;

import jakarta.servlet.ServletConfig;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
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
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.hsqldb.jdbc.JDBCDriver;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.io.TempDir;
import org.pacos.base.component.tab.TabSheetStateStore;
import org.pacos.base.component.workbench.WorkbenchStateStore;
import org.pacos.base.credential.CredentialService;
import org.pacos.base.security.SecretEncryptionService;
import org.pacos.base.variable.VariableProcessor;
import org.pacos.base.window.DesktopWindow;
import org.pacos.base.window.config.WindowConfig;
import org.pacos.core.component.plugin.manager.runtime.IsolatedV2RuntimePreparer;
import org.pacos.core.component.plugin.manager.runtime.PluginExtensions;
import org.pacos.core.component.plugin.manager.runtime.V2RuntimeTestSupport;
import org.pacos.core.component.tabsheet.service.PluginTabSheetStateStore;
import org.pacos.core.component.variable.service.ProcessVariable;
import org.pacos.core.component.workbench.service.PluginWorkbenchStateStore;
import org.pacos.test.fixture.artifact.ArtifactLifecycleFixture;
import org.springframework.mock.web.MockServletConfig;
import org.springframework.mock.web.MockServletContext;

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
        return PluginArtifactArchive.createBundled(fixture, artifact,
                ArtifactLifecycleFixture.class, ArtifactLifecycleFixture.MvcConfiguration.class);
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
        var preparer = V2RuntimeTestSupport.createPreparer();
        URLClassLoader loader;
        try {
            loader = V2RuntimeTestSupport.prepareFixture(preparer, plugin, urls);
        } catch (Exception | Error failure) {
            preparer.close();
            throw failure;
        }
        var thread = Thread.currentThread();
        var original = thread.getContextClassLoader();
        thread.setContextClassLoader(loader);
        try {
            Class<?> type = loader.loadClass(ArtifactLifecycleFixture.class.getName());
            assertSame(loader, type.getClassLoader());
            var config = new MockServletConfig(new MockServletContext(), plugin + "-isolation");
            var runtime = (ArtifactLifecycleProbe) type
                    .getConstructor(ServletConfig.class, String.class, Path.class, Map.class)
                    .newInstance(config, plugin, workingDir, services(plugin));
            return new Activation(loader, runtime, preparer);
        } catch (Exception | Error failure) {
            try {
                loader.close();
                preparer.close();
            } catch (Exception cleanupFailure) {
                failure.addSuppressed(cleanupFailure);
            }
            throw failure;
        } finally {
            thread.setContextClassLoader(original);
        }
    }

    static final class Activation implements AutoCloseable {

        private URLClassLoader loader;
        private ArtifactLifecycleProbe runtime;
        private final IsolatedV2RuntimePreparer preparer;

        private Activation(URLClassLoader loader, ArtifactLifecycleProbe runtime, IsolatedV2RuntimePreparer preparer) {
            this.loader = loader;
            this.runtime = runtime;
            this.preparer = preparer;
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
                    preparer.close();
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
