package org.pacos.core.component.plugin.manager;

import java.net.MalformedURLException;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.Supplier;

import org.pacos.base.event.ModuleEvent;
import org.pacos.core.component.plugin.dto.PluginDTO;
import org.pacos.core.component.plugin.manager.data.PluginDataLoader;
import org.pacos.core.component.plugin.manager.data.PluginJar;
import org.pacos.core.component.plugin.manager.data.PluginShutdownTimeout;
import org.pacos.core.component.plugin.manager.data.PluginStatus;
import org.pacos.core.component.plugin.manager.runtime.IsolatedPluginRuntimeFactory;
import org.pacos.core.component.plugin.manager.runtime.IsolatedV2RuntimePreparer;
import org.pacos.core.component.plugin.manager.runtime.PluginRuntime;
import org.pacos.core.component.plugin.manager.runtime.PluginRuntimeFormat;
import org.pacos.core.component.plugin.manager.runtime.SpringPluginRuntime;
import org.pacos.core.component.plugin.manager.type.PluginStatusEnum;
import org.pacos.core.component.session.service.ServiceListener;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationContext;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.event.ContextClosedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

/**
 * Coordinates plugin runtime transitions and owns their resources and cleanup.
 */
@Component
public class PluginLifecycle {

    private static final Logger LOG = LoggerFactory.getLogger(PluginLifecycle.class);

    private PluginResource pluginResource;
    private volatile boolean platformClosing;
    private final ApplicationContext coreContext;
    private final PluginRuntimeFactory runtimeFactory;
    private final IsolatedPluginRuntimeFactory isolatedRuntimeFactory;
    private final IsolatedV2RuntimePreparer isolatedV2Preparer = new IsolatedV2RuntimePreparer();
    private final SwaggerUIConfigReload swaggerUIConfigReload;
    private final PluginState pluginState;
    private final PluginExtensionRegistry extensionRegistry = new PluginExtensionRegistry();

    private final PluginLifecycleLock lifecycleLock = new PluginLifecycleLock();
    private final Map<PluginDTO, UnregisteredRuntime> retainedStartupContexts = new ConcurrentHashMap<>();
    private final Map<PluginDTO, PluginUnloadProgress> pendingUnloads = new ConcurrentHashMap<>();

    public PluginLifecycle(SwaggerUIConfigReload swaggerUIConfigReload,
                           ApplicationContext coreContext, PluginState pluginState) {
        this.coreContext = coreContext;
        this.runtimeFactory = new PluginRuntimeFactory(coreContext);
        this.isolatedRuntimeFactory = new IsolatedPluginRuntimeFactory(coreContext);
        this.swaggerUIConfigReload = swaggerUIConfigReload;
        this.pluginState = pluginState;
    }

    void initializeResources() {
        PluginResource initialized = new PluginResource(coreContext);
        synchronized (this) {
            pluginResource = initialized;
        }
    }

    private synchronized PluginResource getPluginResource() {
        return pluginResource;
    }

    /**
     * Keeps catalog removal inside the same critical section as runtime cleanup.
     */
    void removePlugin(PluginDTO pluginDTO, Runnable removeFromCatalog) {
        lifecycleLock.execute(pluginDTO, () -> {
            removePluginLocked(pluginDTO, removeFromCatalog);
            return null;
        });
    }

    private void removePluginLocked(PluginDTO plugin, Runnable removeFromCatalog) {
        unloadRuntime(plugin);
        removeFromCatalog.run();
    }

    @Async("pluginContextExecutor")
    public CompletableFuture<Boolean> stopPlugin(PluginDTO plugin) {
        return withLifecycleLock(plugin, () -> stopPluginLocked(plugin));
    }

    @Async("pluginContextExecutor")
    public CompletableFuture<Boolean> startPlugin(PluginDTO plugin) {
        return withLifecycleLock(plugin, () -> startPluginLocked(plugin));
    }

    /** Runs one complete artifact mutation on the lifecycle worker under its artifact reservation. */
    @Async("pluginContextExecutor")
    public CompletableFuture<Void> executeArtifactOperation(PluginDTO plugin, Runnable operation) {
        lifecycleLock.execute(plugin, () -> {
            if (platformClosing) {
                throw new IllegalStateException("Platform shutdown has closed artifact operation admission");
            }
            operation.run();
            return null;
        });
        return CompletableFuture.completedFuture(null);
    }

    boolean startInOperation(PluginDTO plugin) {
        return startPluginLocked(plugin).join();
    }

    boolean stopInOperation(PluginDTO plugin) {
        return stopPluginLocked(plugin).join();
    }

    private CompletableFuture<Boolean> withLifecycleLock(PluginDTO plugin,
                                                         Supplier<CompletableFuture<Boolean>> operation) {
        return lifecycleLock.execute(plugin, operation);
    }

    private CompletableFuture<Boolean> stopPluginLocked(PluginDTO plugin) {
        if (!pluginState.canStop(plugin)) {
            return CompletableFuture.completedFuture(true);
        }

        LOG.info("Stopping plugin {}", plugin);
        try {
            unloadRuntime(plugin);
            changePluginStatus(plugin, PluginStatusEnum.OFF);
            ServiceListener.notifyAll(ModuleEvent.PLUGIN_UNINSTALLED, plugin);
            LOG.info("Plugin {} stopped", plugin);
            return CompletableFuture.completedFuture(true);
        } catch (RuntimeException failure) {
            LOG.error("Plugin could not be stopped: {}", plugin, failure);
            return CompletableFuture.completedFuture(false);
        }
    }

    /**
     * Single unload path for stop, uninstall and failed startup. Retains the
     * exact runtime and completed phases even after removing public discovery.
     * A failed irreversible phase must never be treated as an inactive plugin.
     */
    private void unloadRuntime(PluginDTO plugin) {
        PluginUnloadProgress progress = pendingUnloads.get(plugin);
        if (progress == null) {
            PluginResource resource = getPluginResource();
            PluginDataLoader data = resource == null ? null : resource.get(plugin);
            if (data == null) {
                if (pluginState.canStop(plugin) || retainedStartupContexts.containsKey(plugin)) {
                    changePluginStatus(plugin, PluginStatusEnum.SHUTDOWN);
                    unloadRetainedStartupContext(plugin);
                }
                return;
            }
            progress = new PluginUnloadProgress(data);
            pendingUnloads.put(plugin, progress);
        }
        changePluginStatus(plugin, PluginStatusEnum.SHUTDOWN);
        try {
            PluginDataLoader data = progress.data();
            data.beginWindowShutdown();
            progress.finish(() -> extensionRegistry.notifyWindowsRemoved(data),
                    () -> prepareResources(data),
                    () -> extensionRegistry.unregister(data),
                    () -> getPluginResource().remove(plugin),
                    () -> swaggerUIConfigReload.removeConfiguration(plugin));
            pendingUnloads.remove(plugin, progress);
        } catch (RuntimeException failure) {
            markPreparationFailed(plugin, failure);
            throw failure;
        }
    }

    private void unloadRetainedStartupContext(PluginDTO plugin) {
        try {
            cleanupRetainedStartupContext(plugin);
            swaggerUIConfigReload.removeConfiguration(plugin);
        } catch (RuntimeException failure) {
            markPreparationFailed(plugin, failure);
            throw failure;
        }
    }

    private CompletableFuture<Boolean> startPluginLocked(PluginDTO plugin) {
        PluginJar jarPath = null;
        PluginDataLoader pluginData = null;
        ModuleLogger moduleLogger = null;
        try {
            if (isStartBlocked(plugin)) {
                LOG.warn("Cannot start plugin while platform closes or another runtime is retained: {}", plugin);
                return CompletableFuture.completedFuture(false);
            }
            if (!pluginState.canRun(plugin)) {
                return CompletableFuture.completedFuture(true);
            }
            moduleLogger = openInitializationLog(plugin);
            LOG.info("Initializing plugin {}", plugin.getName());
            changePluginStatus(plugin, PluginStatusEnum.INITIALIZATION);
            // Publish admission before the second shutdown check. A closing
            // platform either sees the admitted artifact or this call backs out.
            if (platformClosing) {
                changePluginStatus(plugin, PluginStatusEnum.OFF);
                return CompletableFuture.completedFuture(false);
            }
            jarPath = new PluginJar(plugin);
            if (!jarPath.exists()) {
                boolean missing = jarPath.isMissing();
                LOG.error("Plugin JAR is {}: {}", missing ? "missing" : "unavailable", jarPath);
                jarPath.closeClassLoader();
                changePluginStatus(plugin, missing ? PluginStatusEnum.FILE_MISSING : PluginStatusEnum.ERROR);
                return CompletableFuture.completedFuture(false);
            }
            PluginRuntimeFormat format = PluginRuntimeFormat.detect(jarPath, plugin.getArtifactName());
            boolean isolated = format != PluginRuntimeFormat.LEGACY;
            if (format == PluginRuntimeFormat.ISOLATED_V2) {
                jarPath = isolatedV2Preparer.prepare(plugin, jarPath);
            } else if (isolated) {
                jarPath = isolatedRuntimeFactory.archive(plugin);
            }
            LOG.info("Plugin {} runtime: {}", plugin.getArtifactName(), format);
            pluginData = isolated ? initializeIsolatedRuntime(plugin, jarPath) : initializePluginContext(plugin, jarPath);
            extensionRegistry.register(pluginData);

            changePluginStatus(plugin, PluginStatusEnum.ON);
            swaggerUIConfigReload.addConfiguration(plugin);
            ServiceListener.notifyAll(ModuleEvent.PLUGIN_INSTALLED, plugin);
            LOG.info("Plugin {} started", plugin);
            return CompletableFuture.completedFuture(true);
        } catch (LinkageError failure) {
            handleStartupFailure(plugin, pluginData, jarPath, new IllegalStateException("Incompatible plugin runtime", failure));
            return CompletableFuture.completedFuture(false);
        } catch (Exception failure) {
            handleStartupFailure(plugin, pluginData, jarPath, failure);
            return CompletableFuture.completedFuture(false);
        } finally {
            if (moduleLogger != null) moduleLogger.stopLogger();
        }
    }

    private ModuleLogger openInitializationLog(PluginDTO plugin) {
        try {
            return new ModuleLogger(plugin.getArtifactName());
        } catch (RuntimeException loggingFailure) {
            LOG.warn("Cannot open initialization log for {}", plugin, loggingFailure);
            return null;
        }
    }

    private PluginDataLoader initializeIsolatedRuntime(PluginDTO plugin, PluginJar jar) throws Exception {
        retainedStartupContexts.put(plugin, new UnregisteredRuntime(jar));
        try {
            var runtime = isolatedRuntimeFactory.open(plugin, jar);
            retainedStartupContexts.put(plugin, new UnregisteredRuntime(runtime));
            runtime.initialize();
            var data = getPluginResource().add(plugin, new PluginDataLoader(runtime));
            retainedStartupContexts.remove(plugin);
            return data;
        } catch (Exception | LinkageError failure) {
            rollbackRetainedStartupContext(plugin, failure);
            throw failure;
        }
    }

    private boolean isStartBlocked(PluginDTO plugin) {
        return platformClosing || pluginState.getState(plugin) == PluginStatusEnum.STOP_FAILED
                || pluginState.getPlugins().stream()
                .filter(candidate -> !plugin.equals(candidate) && plugin.equalsWithoutVersion(candidate))
                .anyMatch(pluginState::canStop);
    }

    private void handleStartupFailure(PluginDTO plugin, PluginDataLoader data, PluginJar jar, Exception failure) {
        if (data != null) {
            try {
                unloadRuntime(plugin);
            } catch (RuntimeException cleanupFailure) {
                failure.addSuppressed(cleanupFailure);
                markPreparationFailed(plugin, failure);
                return;
            }
        } else if (retainedStartupContexts.containsKey(plugin)) {
            markPreparationFailed(plugin, failure);
            return;
        } else if (jar != null) {
            safeExecution(jar::closeClassLoader, failure::addSuppressed);
        }
        changePluginStatus(plugin, PluginStatusEnum.ERROR);
        LOG.error(failure.getMessage(), failure);
    }

    private PluginDataLoader initializePluginContext(PluginDTO plugin, PluginJar pluginJar)
            throws MalformedURLException {
        ConfigurableApplicationContext pluginContext =
                runtimeFactory.createContext(pluginJar, plugin.getArtifactName());
        try {
            return getPluginResource().add(plugin, pluginContext, pluginJar);
        } catch (RuntimeException e) {
            var retained = new UnregisteredRuntime(pluginContext, pluginJar);
            retainedStartupContexts.put(plugin, retained);
            rollbackRetainedStartupContext(plugin, e);
            throw e;
        }
    }

    private void prepareResources(PluginDataLoader data) {
        getPluginResource().prepareDependentsForShutdown(data);
        data.prepareForShutdown();
    }

    private void markPreparationFailed(PluginDTO plugin, Exception failure) {
        LOG.error("Plugin shutdown failed; retained teardown state for retry: {}", plugin.toArtifact(), failure);
        if (pluginState.getState(plugin) != PluginStatusEnum.STOP_FAILED) {
            changePluginStatus(plugin, PluginStatusEnum.STOP_FAILED);
        }
    }

    private void rollbackRetainedStartupContext(PluginDTO plugin, Throwable failure) {
        try {
            cleanupRetainedStartupContext(plugin);
        } catch (RuntimeException cleanupFailure) {
            failure.addSuppressed(cleanupFailure);
        }
    }

    private void cleanupRetainedStartupContext(PluginDTO plugin) {
        UnregisteredRuntime retained = retainedStartupContexts.get(plugin);
        if (retained == null) {
            return;
        }
        retained.finish();
        retainedStartupContexts.remove(plugin, retained);
    }

    /**
     * Best-effort application shutdown. Child context close events bubble to the
     * parent, so act only on the owning core context. Unlike an interactive
     * unload, JVM/application shutdown itself cannot be vetoed by this callback.
     */
    @EventListener
    public void onPlatformClosing(ContextClosedEvent event) {
        if (event.getApplicationContext() != coreContext) {
            return;
        }
        platformClosing = true;
        if (getPluginResource() == null) {
            closeV2HostSources();
            return;
        }
        boolean allStopped = true;
        for (PluginDTO plugin : pluginState.getPlugins()) {
            try {
                boolean stopped = lifecycleLock.execute(plugin, () -> stopPluginLocked(plugin).join());
                if (!stopped) {
                    LOG.error("Plugin resources remain during platform shutdown: {}", plugin);
                    allStopped = false;
                }
            } catch (RuntimeException failure) {
                LOG.error("Plugin shutdown failed during platform close: {}", plugin, failure);
                allStopped = false;
            }
        }
        if (allStopped) closeV2HostSources();
    }

    private void closeV2HostSources() {
        try {
            isolatedV2Preparer.close();
        } catch (java.io.IOException failure) {
            LOG.error("Unable to release V2 host artifact sources", failure);
        }
    }

    /** Tracks teardown of a refreshed but not yet discoverable plugin context. */
    private static final class UnregisteredRuntime {
        private final Runnable prepare;
        private final Runnable closeContext;
        private final Runnable closeArchive;
        private final PluginShutdownTimeout shutdown = new PluginShutdownTimeout();
        private boolean prepared;
        private boolean contextClosed;

        private UnregisteredRuntime(ConfigurableApplicationContext context, PluginJar jar) {
            var runtime = new SpringPluginRuntime(context, jar);
            this.prepare = runtime::prepareForShutdown;
            this.closeContext = runtime::closeContext;
            this.closeArchive = runtime::closeArchive;
        }

        private UnregisteredRuntime(PluginRuntime runtime) {
            this.prepare = runtime::prepareForShutdown;
            this.closeContext = runtime::close;
            this.closeArchive = null;
        }

        private UnregisteredRuntime(PluginJar jar) {
            this.prepare = null;
            this.closeContext = null;
            this.closeArchive = jar::closeClassLoader;
        }

        private void finish() {
            if (!prepared) {
                if (prepare != null) {
                    shutdown.run("retained plugin shutdown preparation", prepare);
                }
                prepared = true;
            }
            if (!contextClosed) {
                if (closeContext != null) {
                    shutdown.run("retained plugin context close", closeContext);
                }
                contextClosed = true;
            }
            if (closeArchive != null) {
                shutdown.run("retained plugin classloader close", closeArchive);
            }
        }
    }

    private static boolean safeExecution(Runnable action, Consumer<Exception> onFailure) {
        try {
            action.run();
            return true;
        } catch (Exception e) {
            onFailure.accept(e);
            return false;
        }
    }

    private void changePluginStatus(PluginDTO plugin, PluginStatusEnum pluginStateEnum) {
        pluginState.setState(plugin, pluginStateEnum);
        ServiceListener.notifyAll(ModuleEvent.PLUGIN_INSTALL_STATE_CHANGED, new PluginStatus(plugin, pluginStateEnum));
    }
}
