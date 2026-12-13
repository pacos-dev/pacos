package org.pacos.core.component.plugin.manager.isolation;

import java.lang.ref.WeakReference;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;
import org.pacos.base.window.DesktopWindow;
import org.pacos.base.window.config.WindowConfig;
import org.pacos.core.component.plugin.manager.UnloadProgressProbe;
import org.pacos.core.component.plugin.manager.data.PluginDataLoader;
import org.pacos.core.component.plugin.manager.runtime.PluginExtensions;
import org.pacos.core.component.plugin.manager.runtime.PluginRuntime;
import org.pacos.core.component.plugin.manager.runtime.PluginHttpEndpoint;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Isolated("Uses an isolated working directory and real shutdown workers")
@EnabledIfSystemProperty(named = "pacos.test.pluginIsolation.unloadCursor", matches = "true")
class PluginUnloadIsolationExperimentTest {

    @TempDir
    Path tempDir;

    @Test
    void whenRetryUnloadOfPrivateRuntimeThenCompletedPhasesAreNotRepeatedAndOtherPluginSurvives() throws Exception {
        Path working = Files.createDirectory(tempDir.resolve("working"));
        String previousDir = System.getProperty("workingDir");
        System.setProperty("workingDir", working.toString());
        try {
            var retired = runExperiment(working);
            MultiPluginIsolationExperimentTest.verifyCollected("unload-cursor-all", retired);
        } finally {
            if (previousDir == null) {
                System.clearProperty("workingDir");
            } else {
                System.setProperty("workingDir", previousDir);
            }
        }
    }

    private List<WeakReference<ClassLoader>> runExperiment(Path working) throws Exception {
        URL[] proxyArchive = archive("proxy");
        URL[] explorerArchive = archive("explorer");
        Path proxyDir = Files.createDirectory(working.resolve("proxy"));
        Path explorerDir = Files.createDirectory(working.resolve("explorer"));
        var retired = new ArrayList<WeakReference<ClassLoader>>();
        try (var explorer = MultiPluginIsolationExperimentTest.open("explorer", 1, explorerArchive, explorerDir)) {
            String expected = explorer.inspect();
            for (int cycle = 1; cycle <= 4; cycle++) {
                retired.add(retireProxy(cycle, proxyArchive, proxyDir));
                assertEquals(expected, explorer.inspect());
            }
            MultiPluginIsolationExperimentTest.verifyCollected("unload-cursor-proxy", retired);
            assertEquals(expected, explorer.inspect());
            explorer.prepareShutdown();
            retired.add(explorer.reference());
        }
        return retired;
    }

    private URL[] archive(String plugin) throws Exception {
        Path artifact = Path.of(System.getProperty("pacos.test.pluginIsolation." + plugin + ".jar")).toAbsolutePath();
        assertTrue(Files.isRegularFile(artifact), plugin);
        return MultiPluginIsolationExperimentTest.archive(plugin, artifact, tempDir.resolve(plugin + "-fixture.jar"));
    }

    private static void onShutdownWorker(Runnable action) {
        Thread thread = Thread.currentThread();
        ClassLoader original = thread.getContextClassLoader();
        assertTrue(thread.getName().startsWith("pacos-plugin-shutdown-"));
        try {
            action.run();
        } finally {
            assertSame(original, thread.getContextClassLoader());
        }
    }

    private WeakReference<ClassLoader> retireProxy(int cycle, URL[] archive, Path working) throws Exception {
        try (var activation = MultiPluginIsolationExperimentTest.open("proxy", cycle, archive, working)) {
            var phases = new ArrayList<String>();
            var veto = new AtomicBoolean(true);
            var unregisterFailure = new AtomicBoolean(true);
            var runtime = new PluginRuntime() {
                @Override
                public PluginExtensions discoverExtensions() {
                    return activation.discoverExtensions();
                }

                @Override
                public <T extends WindowConfig> T resolveWindowConfig(Class<T> type) {
                    return activation.resolveWindowConfig(type);
                }

                @Override
                public DesktopWindow createWindow(WindowConfig config) {
                    return activation.createWindow(config);
                }

                @Override
                public PluginHttpEndpoint httpEndpoint() {
                    return null;
                }

                @Override
                public void prepareForShutdown() {
                    onShutdownWorker(activation::prepareShutdown);
                }

                @Override
                public void close() {
                    onShutdownWorker(() -> {
                        phases.add("close");
                        try {
                            activation.close();
                        } catch (Exception failure) {
                            throw new IllegalStateException("Runtime close failed", failure);
                        }
                    });
                }
            };
            var data = new PluginDataLoader(runtime);
            assertEquals(1, data.getWindowConfigSet().size());
            assertEquals(1, data.getSettingsTab().size());
            assertThrows(IllegalStateException.class, data::context);
            assertSame(activation.reference().get(), data.getWindowConfigSet().iterator().next().getClass().getClassLoader());
            var config = data.getWindowConfigSet().iterator().next();
            assertSame(config, data.resolveWindowConfig(config.getClass()));
            data.beginWindowShutdown();
            assertThrows(IllegalStateException.class, () -> data.resolveWindowConfig(config.getClass()));
            assertThrows(IllegalStateException.class, () -> data.createWindow(config));
            data.cancelWindowShutdown();
            assertSame(config, data.resolveWindowConfig(config.getClass()));
            var cursor = new UnloadProgressProbe(data);
            Runnable closeWindows = () -> phases.add("windows");
            Runnable prepare = () -> {
                phases.add("prepare");
                if (veto.get()) {
                    throw new IllegalStateException("Dependent still active");
                }
                data.prepareForShutdown();
            };
            Runnable unregister = () -> {
                phases.add("unregister");
                if (unregisterFailure.getAndSet(false)) {
                    throw new IllegalStateException("Extension removal failed");
                }
            };
            Runnable removeDiscovery = () -> phases.add("discovery");
            Runnable removeDocumentation = () -> phases.add("documentation");
            String expected = activation.inspect();
            var reference = activation.reference();

            assertThrows(IllegalStateException.class, () -> cursor.finish(closeWindows, prepare, unregister,
                    removeDiscovery, removeDocumentation));
            assertEquals(List.of("windows", "prepare"), phases);
            assertEquals(expected, activation.inspect());
            veto.set(false);

            assertThrows(IllegalStateException.class, () -> cursor.finish(closeWindows, prepare, unregister,
                    removeDiscovery, removeDocumentation));
            assertEquals(List.of("windows", "prepare", "prepare", "unregister"), phases);
            assertEquals(expected, activation.inspect());

            cursor.finish(closeWindows, prepare, unregister, removeDiscovery, removeDocumentation);
            assertEquals(List.of("windows", "prepare", "prepare", "unregister", "unregister",
                    "discovery", "close", "documentation"), phases);
            cursor.finish(closeWindows, prepare, unregister, removeDiscovery, removeDocumentation);
            assertEquals(8, phases.size());
            System.out.println("UNLOAD CURSOR cycle=" + cycle + " phases=" + phases);
            return reference;
        }
    }
}
