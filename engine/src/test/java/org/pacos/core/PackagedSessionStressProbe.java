package org.pacos.core;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import org.pacos.config.property.WorkingDir;
import org.pacos.core.component.plugin.dto.PluginDTO;
import org.pacos.core.component.plugin.manager.PluginManager;
import org.pacos.core.component.plugin.manager.PluginResource;
import org.pacos.core.component.plugin.manager.PluginState;
import org.pacos.core.component.plugin.manager.type.PluginStatusEnum;
import org.pacos.core.component.plugin.service.PluginInstallService;
import org.pacos.core.component.plugin.service.PluginService;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import static org.pacos.core.PackagedPluginLifecycleProbe.browserStep;
import static org.pacos.core.PackagedPluginLifecycleProbe.require;

/** Real lifecycle with deliberately saturated, bounded Vaadin executor in a disposable host. */
// The stress probe deliberately holds executor saturation and polls external asynchronous state with a bounded deadline.
@SuppressWarnings("java:S2925")
final class PackagedSessionStressProbe {

    private PackagedSessionStressProbe() {
    }

    static void run(ConfigurableApplicationContext context, Path proxyJar, Path databaseJar, Path browser)
            throws Exception {
        require(browser != null, "Session stress requires the browser companion");
        var proxy = PackagedPluginLifecycleProbe.readPlugin(proxyJar, "proxy");
        var database = PackagedPluginLifecycleProbe.readPlugin(databaseJar, "database");
        var manager = context.getBean(PluginManager.class);
        var state = context.getBean(PluginState.class);
        install(context, proxy, proxyJar);
        install(context, database, databaseJar);
        for (int cycle = 1; cycle <= 3; cycle++) {
            browserStep(browser, cycle, "ready", "opened");
            var executor = context.getBean("VaadinTaskExecutor", ThreadPoolTaskExecutor.class);
            CountDownLatch release = new CountDownLatch(1);
            try {
                saturate(executor, release);
                if (cycle == 3) {
                    var uninstall = manager.uninstallPlugin(database);
                    await(() -> state.getState(database) == PluginStatusEnum.SHUTDOWN);
                    Thread.sleep(1000);
                    release.countDown();
                    uninstall.get(90, TimeUnit.SECONDS);
                    require(!state.getPlugins().contains(database), "Database state retained after uninstall");
                    require(context.getBean(PluginService.class)
                            .findByArtifactNameAndGroupId(database.getArtifactName(), database.getGroupId()).isEmpty(),
                            "Database catalog retained after uninstall");
                    require(Files.notExists(archive(database)), "Database archive retained after uninstall");
                } else {
                    var stop = manager.stopPlugin(database);
                    await(() -> state.getState(database) == PluginStatusEnum.SHUTDOWN);
                    Thread.sleep(1000);
                    release.countDown();
                    require(stop.get(90, TimeUnit.SECONDS), "Database stop failed");
                    require(state.getState(database) == PluginStatusEnum.OFF, "Database not OFF");
                    require(Files.isRegularFile(archive(database)), "Stop removed installed archive");
                }
            } finally {
                release.countDown();
            }
            require(PluginResource.getAllWindowConfig().stream().noneMatch(config ->
                    config.getClass().getName().startsWith("org.pacos.plugin.database.")),
                    "Database window discovery retained");
            require(state.getState(proxy) == PluginStatusEnum.ON, "Survivor plugin stopped");
            browserStep(browser, cycle, "removed", "confirmed");
            if (cycle < 3) {
                require(manager.startPlugin(database).get(90, TimeUnit.SECONDS), "Database restart failed");
                require(state.getState(database) == PluginStatusEnum.ON, "Database not ON after restart");
                browserStep(browser, cycle, "started", "restored");
            }
            System.out.println("SESSION STRESS CYCLE " + cycle + " COMPLETE");
        }
        browserStep(browser, 3, "done", "done-confirmed");
        System.out.println("PACKAGED SESSION STRESS SUCCESS");
    }

    private static void install(ConfigurableApplicationContext context, PluginDTO plugin, Path source)
            throws Exception {
        Path target = archive(plugin);
        Files.createDirectories(target.getParent());
        Files.copy(source, target);
        context.getBean(PluginInstallService.class).savePlugin(plugin);
        require(context.getBean(PluginManager.class).startPlugin(plugin).get(90, TimeUnit.SECONDS),
                "Plugin startup failed: " + plugin.getArtifactName());
    }

    private static Path archive(PluginDTO plugin) {
        return WorkingDir.getLibPath().resolve(plugin.toArtifact().getJarPath());
    }

    private static void saturate(ThreadPoolTaskExecutor executor, CountDownLatch release) throws Exception {
        var pool = executor.getThreadPoolExecutor();
        await(() -> pool.getActiveCount() == 0 && pool.getQueue().isEmpty());
        Runnable blocker = () -> {
            try {
                release.await();
            } catch (InterruptedException failure) {
                Thread.currentThread().interrupt();
            }
        };
        long deadline = System.nanoTime() + Duration.ofSeconds(15).toNanos();
        while (System.nanoTime() < deadline) {
            try {
                pool.execute(blocker);
            } catch (RejectedExecutionException expected) {
                Thread.sleep(30);
                if (pool.getActiveCount() == pool.getMaximumPoolSize()
                        && pool.getQueue().remainingCapacity() == 0) {
                    System.out.println("SESSION STRESS SATURATED workers=" + pool.getActiveCount()
                            + " queued=" + pool.getQueue().size());
                    return;
                }
            }
        }
        throw new IllegalStateException("Could not saturate Vaadin executor");
    }

    private static void await(Supplier<Boolean> condition) throws Exception {
        long deadline = System.nanoTime() + Duration.ofSeconds(15).toNanos();
        while (!condition.get() && System.nanoTime() < deadline) {
            Thread.sleep(20);
        }
        require(condition.get(), "Stress probe condition did not converge");
    }
}
