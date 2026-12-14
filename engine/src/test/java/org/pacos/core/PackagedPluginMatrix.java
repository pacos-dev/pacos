package org.pacos.core;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.management.ManagementFactory;
import java.lang.ref.WeakReference;
import java.net.http.HttpClient;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.concurrent.TimeUnit;

import org.pacos.base.window.config.WindowConfig;
import org.pacos.config.property.WorkingDir;
import org.pacos.core.component.plugin.dto.PluginDTO;
import org.pacos.core.component.plugin.manager.PluginManager;
import org.pacos.core.component.plugin.manager.PluginResource;
import org.pacos.core.component.plugin.manager.PluginState;
import org.pacos.core.component.plugin.manager.runtime.PluginClassLoader;
import org.pacos.core.component.plugin.manager.type.PluginStatusEnum;
import org.pacos.core.component.plugin.service.PluginInstallService;
import org.pacos.core.component.plugin.service.PluginService;
import org.springframework.context.ConfigurableApplicationContext;

final class PackagedPluginMatrix {

    private static final List<String> ORDER = List.of("proxy", "apinity", "database", "explorer", "glogg", "mockserver");

    private PackagedPluginMatrix() {
    }

    static void run(ConfigurableApplicationContext context, Path directory, Path browser,
                    HttpClient client, int port, String token) throws Exception {
        var bundles = new LinkedHashMap<PluginDTO, Path>();
        try (var files = Files.list(directory)) {
            for (Path file : files.filter(path -> path.toString().endsWith(".jar")).toList()) {
                var plugin = PackagedPluginLifecycleProbe.readPlugin(file, null);
                bundles.put(plugin, file);
            }
        }
        var order = new ArrayList<>(ORDER);
        if (bundles.keySet().stream().anyMatch(plugin -> "automata".equals(plugin.getArtifactName()))) {
            order.add("automata");
        }
        var plugins = order.stream().map(name -> bundles.keySet().stream()
                .filter(plugin -> name.equals(plugin.getArtifactName())).findFirst().orElseThrow()).toList();
        snapshot("baseline");
        for (var plugin : plugins) {
            start(context, plugin, bundles.get(plugin));
        }
        verifyHealthy(plugins);
        if (browser != null) {
            var titles = plugins.stream().map(PackagedPluginMatrix::title).toList();
            var cycles = new ArrayList<>(titles);
            cycles.addAll(titles);
            Files.write(browser.resolve("titles"), cycles);
            Files.writeString(browser.resolve("port"), Integer.toString(port));
        }
        System.gc();
        snapshot("all-active");
        List<WeakReference<ClassLoader>> retired = new ArrayList<>();
        int cycle = 0;
        for (var plugin : plugins) {
            retired.add(remove(context, plugin, browser, ++cycle, client, port, token));
            start(context, plugin, bundles.get(plugin));
            verifyHealthy(plugins);
        }
        PackagedPluginLifecycleProbe.awaitCollection(retired);
        System.out.println("PACKAGED MATRIX RETIRED COLLECTED: " + retired.size() + "/" + retired.size());
        for (var plugin : plugins) {
            retired.add(remove(context, plugin, browser, ++cycle, client, port, token));
        }
        PackagedPluginLifecycleProbe.awaitCollection(retired);
        snapshot("all-retired");
        System.out.println("PACKAGED MATRIX LOADERS COLLECTED: " + retired.size() + "/" + retired.size());
        PackagedPluginLifecycleProbe.browserStep(browser, cycle, "done", "done-confirmed");
    }

    private static String title(PluginDTO plugin) {
        return PluginResource.getAllWindowConfig().stream()
                .filter(WindowConfig::isApplication)
                .filter(config -> config.getClass().getName().startsWith(prefix(plugin)))
                .findFirst().orElseThrow().title();
    }

    private static String prefix(PluginDTO plugin) {
        return "org.pacos.plugin." + plugin.getArtifactName() + ".";
    }

    private static void start(ConfigurableApplicationContext context, PluginDTO plugin, Path source) throws Exception {
        Path target = WorkingDir.getLibPath().resolve(plugin.toArtifact().getJarPath());
        Files.createDirectories(target.getParent());
        Files.copy(source, target);
        context.getBean(PluginInstallService.class).savePlugin(plugin);
        PackagedPluginLifecycleProbe.require(context.getBean(PluginManager.class).startPlugin(plugin)
                .get(120, TimeUnit.SECONDS), "Startup failed: " + plugin.getArtifactName());
        PackagedPluginLifecycleProbe.require(context.getBean(PluginState.class).getState(plugin) == PluginStatusEnum.ON,
                "Plugin not ON: " + plugin.getArtifactName());
        System.out.println("MATRIX ACTIVE " + plugin.getArtifactName());
    }

    private static void verifyHealthy(List<PluginDTO> plugins) throws Exception {
        var windows = PluginResource.getAllWindowConfig();
        var loaders = new ArrayList<ClassLoader>();
        for (var plugin : plugins) {
            var config = windows.stream().filter(candidate -> candidate.getClass().getName().startsWith(prefix(plugin)))
                    .findFirst().orElseThrow();
            var loader = config.getClass().getClassLoader();
            PackagedPluginLifecycleProbe.require(loader instanceof PluginClassLoader, "Not a plugin loader");
            PackagedPluginLifecycleProbe.require(loader.loadClass("org.springframework.context.ApplicationContext")
                    .getClassLoader() == loader, "Spring not private: " + plugin.getArtifactName());
            loaders.add(loader);
        }
        PackagedPluginLifecycleProbe.require(loaders.stream().distinct().count() == plugins.size(),
                "Plugin loader identities overlap");
    }

    private static WeakReference<ClassLoader> remove(ConfigurableApplicationContext context, PluginDTO plugin,
                                                     Path browser, int cycle, HttpClient client, int port, String token)
            throws Exception {
        var reference = reference(plugin);
        if (browser != null) {
            PluginResource.getAllWindowConfig().stream()
                    .filter(WindowConfig::isApplication)
                    .filter(config -> !config.getClass().getName().startsWith(prefix(plugin)))
                    .filter(config -> config.getClass().getName().startsWith("org.pacos.plugin."))
                    .findFirst().ifPresent(config -> {
                        try {
                            Files.writeString(browser.resolve(cycle + "-survivor"), config.title());
                        } catch (IOException failure) {
                            throw new UncheckedIOException(failure);
                        }
                    });
        }
        if ("proxy".equals(plugin.getArtifactName())) {
            PackagedPluginLifecycleProbe.verifyActive(context, client, port, token);
        }
        PackagedPluginLifecycleProbe.browserStep(browser, cycle, "ready", "opened");
        context.getBean(PluginManager.class).uninstallPlugin(plugin).get(120, TimeUnit.SECONDS);
        PackagedPluginLifecycleProbe.require(!context.getBean(PluginState.class).getPlugins().contains(plugin),
                "Plugin state retained");
        PackagedPluginLifecycleProbe.require(context.getBean(PluginService.class)
                .findByArtifactNameAndGroupId(plugin.getArtifactName(), plugin.getGroupId()).isEmpty(),
                "Plugin catalog retained");
        PackagedPluginLifecycleProbe.require(Files.notExists(WorkingDir.getLibPath().resolve(plugin.toArtifact().getJarPath())),
                "Plugin archive retained");
        PackagedPluginLifecycleProbe.require(PluginResource.loadHttpEndpointForPluginName(plugin.getArtifactName()).isEmpty(),
                "Plugin REST discovery retained");
        PackagedPluginLifecycleProbe.require(PluginResource.getAllWindowConfig().stream()
                .noneMatch(config -> config.getClass().getName().startsWith(prefix(plugin))), "Plugin window retained");
        PackagedPluginLifecycleProbe.browserStep(browser, cycle, "removed", "confirmed");
        System.out.println("MATRIX REMOVED " + cycle + " " + plugin.getArtifactName());
        return reference;
    }

    private static WeakReference<ClassLoader> reference(PluginDTO plugin) {
        return new WeakReference<>(PluginResource.getAllWindowConfig().stream()
                .filter(config -> config.getClass().getName().startsWith(prefix(plugin)))
                .findFirst().orElseThrow().getClass().getClassLoader());
    }

    private static void snapshot(String phase) {
        System.out.println("MATRIX RESOURCES " + phase + " heap=" +
                ManagementFactory.getMemoryMXBean().getHeapMemoryUsage().getUsed() + " threads=" +
                ManagementFactory.getThreadMXBean().getThreadCount() + " classes=" +
                ManagementFactory.getClassLoadingMXBean().getLoadedClassCount());
    }
}
