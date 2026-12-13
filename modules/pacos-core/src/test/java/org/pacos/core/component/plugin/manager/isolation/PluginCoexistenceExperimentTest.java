package org.pacos.core.component.plugin.manager.isolation;

import java.lang.management.ManagementFactory;
import java.lang.ref.WeakReference;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@EnabledIfSystemProperty(named = "pacos.test.pluginIsolation.coexistence", matches = "true")
class PluginCoexistenceExperimentTest {

    private static final List<String> PLUGINS = List.of("proxy", "apinity", "database", "explorer", "glogg", "mockserver");

    @TempDir
    Path tempDir;

    @Test
    void whenRestartEachPluginThenOtherActivePluginsRemainUsable() throws Exception {
        Path workingDir = Files.createDirectory(tempDir.resolve("working"));
        String originalDir = System.getProperty("workingDir");
        System.setProperty("workingDir", workingDir.toString());
        try {
            snapshot("baseline", Map.of());
            var retired = runCoexistence(workingDir);
            MultiPluginIsolationExperimentTest.verifyCollected("coexistence-all", retired);
            snapshot("after-collection", Map.of());
        } finally {
            if (originalDir == null) {
                System.clearProperty("workingDir");
            } else {
                System.setProperty("workingDir", originalDir);
            }
        }
    }

    private List<WeakReference<ClassLoader>> runCoexistence(Path workingDir) throws Exception {
        var active = new LinkedHashMap<String, MultiPluginIsolationExperimentTest.Activation>();
        var expected = new LinkedHashMap<String, String>();
        var archives = new LinkedHashMap<String, URL[]>();
        var directories = new LinkedHashMap<String, Path>();
        var retired = new ArrayList<WeakReference<ClassLoader>>();
        try {
            for (String plugin : PLUGINS) {
                Path jar = Path.of(System.getProperty("pacos.test.pluginIsolation." + plugin + ".jar")).toAbsolutePath();
                assertTrue(Files.isRegularFile(jar), plugin);
                Path directory = Files.createDirectory(workingDir.resolve(plugin));
                directories.put(plugin, directory);
                archives.put(plugin, MultiPluginIsolationExperimentTest.archive(plugin, jar,
                        tempDir.resolve(plugin + "-fixture.jar")));
                var activation = MultiPluginIsolationExperimentTest.open(plugin, 1, archives.get(plugin), directory);
                active.put(plugin, activation);
                expected.put(plugin, activation.inspect());
                System.out.println("ACTIVE " + plugin + " " + expected.get(plugin));
            }
            System.gc();
            snapshot("all-active", active);
            for (String plugin : PLUGINS) {
                retired.add(retire(active.remove(plugin)));
                assertHealthy(active, expected);
                var replacement = MultiPluginIsolationExperimentTest.open(plugin, 2, archives.get(plugin), directories.get(plugin));
                active.put(plugin, replacement);
                assertHealthy(active, expected);
                snapshot("restarted-" + plugin, active);
            }
            MultiPluginIsolationExperimentTest.verifyCollected("coexistence-retired-while-active", retired);
            assertHealthy(active, expected);
            for (String plugin : PLUGINS) {
                retired.add(retire(active.remove(plugin)));
                assertHealthy(active, expected);
            }
            snapshot("all-stopped", active);
            return retired;
        } finally {
            closeRemaining(active);
        }
    }

    private static void closeRemaining(Map<String, MultiPluginIsolationExperimentTest.Activation> active) throws Exception {
        Exception failure = null;
        for (var activation : active.values()) {
            try {
                activation.close();
            } catch (Exception cleanupFailure) {
                if (failure == null) {
                    failure = cleanupFailure;
                } else {
                    failure.addSuppressed(cleanupFailure);
                }
            }
        }
        if (failure != null) {
            throw failure;
        }
    }

    private static WeakReference<ClassLoader> retire(MultiPluginIsolationExperimentTest.Activation activation) throws Exception {
        try (activation) {
            activation.prepareShutdown();
            return activation.reference();
        }
    }

    private static void assertHealthy(Map<String, MultiPluginIsolationExperimentTest.Activation> active,
                                      Map<String, String> expected) throws Exception {
        for (var entry : active.entrySet()) {
            assertEquals(expected.get(entry.getKey()), entry.getValue().inspect(), entry.getKey());
        }
    }

    private static void snapshot(String phase, Map<String, MultiPluginIsolationExperimentTest.Activation> active) {
        System.out.println("COEXISTENCE " + phase + " active=" + active.size()
                + " jvmThreads=" + Thread.getAllStackTraces().size()
                + " heapUsedBytes=" + ManagementFactory.getMemoryMXBean().getHeapMemoryUsage().getUsed()
                + " loadedClasses=" + ManagementFactory.getClassLoadingMXBean().getLoadedClassCount());
        active.forEach((plugin, activation) -> System.out.println("RESOURCE " + phase + " " + plugin
                + " tcclThreads=" + activation.threadCount() + " " + activation.resources()));
    }
}
