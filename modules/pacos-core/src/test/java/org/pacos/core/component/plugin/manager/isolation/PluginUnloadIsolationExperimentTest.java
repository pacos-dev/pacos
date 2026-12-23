package org.pacos.core.component.plugin.manager.isolation;

import java.lang.ref.WeakReference;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;
import org.pacos.base.window.DesktopWindow;
import org.pacos.base.window.config.WindowConfig;
import org.pacos.core.component.plugin.dto.PluginDTO;
import org.pacos.core.component.plugin.manager.PluginResource;
import org.pacos.core.component.plugin.manager.UnloadProgressProbe;
import org.pacos.core.component.plugin.manager.data.PluginDataLoader;
import org.pacos.core.component.plugin.manager.runtime.PermissionDefinition;
import org.pacos.core.component.plugin.manager.runtime.PluginActivation;
import org.pacos.core.component.plugin.manager.runtime.PluginActivationListener;
import org.pacos.core.component.plugin.manager.runtime.PluginActivationShutdownPreparation;
import org.pacos.core.component.plugin.manager.runtime.PluginExtensions;
import org.pacos.core.component.plugin.manager.runtime.PluginHttpEndpoint;
import org.pacos.core.component.plugin.manager.runtime.PluginPermissionDiscovery;
import org.pacos.core.component.plugin.manager.runtime.PluginRuntime;
import org.springframework.context.support.GenericApplicationContext;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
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
        var history = new ActivationHistory();
        var veto = new AtomicBoolean(true);
        var plugin = new PluginDTO();
        plugin.setGroupId("org.pacos.plugin");
        plugin.setArtifactName("proxy");
        plugin.setVersion("0.1.0-SNAPSHOT");
        try (var host = new GenericApplicationContext();
             var explorer = MultiPluginIsolationExperimentTest.open("explorer", 1, explorerArchive, explorerDir)) {
            host.registerBean(PluginActivationListener.class, () -> history);
            host.registerBean(PluginActivationShutdownPreparation.class, () -> target -> {
                if (veto.get()) {
                    throw new IllegalStateException("Dependent still active");
                }
            });
            host.refresh();
            var registry = new PluginResource(host);
            String expected = explorer.inspect();
            for (int cycle = 1; cycle <= 4; cycle++) {
                veto.set(true);
                retired.add(retireProxy(cycle, proxyArchive, proxyDir, registry, plugin, veto));
                assertEquals(expected, explorer.inspect());
            }
            MultiPluginIsolationExperimentTest.verifyCollected("unload-cursor-proxy", retired);
            assertEquals(expected, explorer.inspect());
            history.verify();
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

    private WeakReference<ClassLoader> retireProxy(int cycle, URL[] archive, Path working,
                                                    PluginResource registry, PluginDTO plugin, AtomicBoolean veto)
            throws Exception {
        try (var activation = MultiPluginIsolationExperimentTest.open("proxy", cycle, archive, working)) {
            var phases = new ArrayList<String>();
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
                public Set<PermissionDefinition> discoverPermissions() {
                    return PluginPermissionDiscovery.scan(activation.reference().get());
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
            var data = registry.add(plugin, new PluginDataLoader(runtime));
            assertEquals(1, data.getWindowConfigSet().size());
            assertEquals(1, data.getSettingsTab().size());
            assertThrows(IllegalStateException.class, data::context);
            assertSame(activation.reference().get(), data.getWindowConfigSet().iterator().next().getClass().getClassLoader());
            var config = data.getWindowConfigSet().iterator().next();
            assertSame(config, data.resolveWindowConfig(config.getClass()));
            data.beginWindowShutdown();
            var configType = config.getClass();
            assertThrows(IllegalStateException.class, () -> data.resolveWindowConfig(configType));
            assertThrows(IllegalStateException.class, () -> data.createWindow(config));
            data.cancelWindowShutdown();
            assertSame(config, data.resolveWindowConfig(config.getClass()));
            var cursor = new UnloadProgressProbe(data);
            Runnable closeWindows = () -> phases.add("windows");
            Runnable prepare = () -> {
                phases.add("prepare");
                registry.prepareDependentsForShutdown(data);
                data.prepareForShutdown();
            };
            Runnable unregister = () -> {
                phases.add("unregister");
                if (unregisterFailure.getAndSet(false)) {
                    throw new IllegalStateException("Extension removal failed");
                }
            };
            Runnable removeDiscovery = () -> {
                phases.add("discovery");
                registry.remove(plugin);
            };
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
            assertNull(registry.get(plugin));
            System.out.println("UNLOAD CURSOR cycle=" + cycle + " phases=" + phases);
            return reference;
        }
    }

    private static final class ActivationHistory implements PluginActivationListener {

        private final List<PluginActivation> initialized = new ArrayList<>();
        private final List<PluginActivation> removed = new ArrayList<>();
        private final Set<PermissionDefinition> permissions = new HashSet<>();

        @Override
        public void initialized(PluginActivation activation, Set<PermissionDefinition> definitions) {
            initialized.add(activation);
            permissions.addAll(definitions);
        }

        @Override
        public void removed(PluginActivation activation) {
            removed.add(activation);
        }

        private void verify() {
            assertEquals(4, initialized.size());
            assertEquals(initialized, removed);
            assertEquals(4, initialized.stream().map(PluginActivation::id).distinct().count());
            assertEquals(Set.of("proxy.view", "proxy.configuration", "proxy.runtime",
                            "proxy.api.server.read", "proxy.api.server.control", "proxy.api.server.destination.update"),
                    permissions.stream().map(PermissionDefinition::getKey).filter(key -> key.startsWith("proxy."))
                            .collect(Collectors.toSet()));
            assertTrue(permissions.stream().allMatch(permission -> permission.getClass() == PermissionDefinition.class));
        }
    }

}
