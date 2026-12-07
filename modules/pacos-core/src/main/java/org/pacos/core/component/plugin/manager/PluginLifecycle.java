package org.pacos.core.component.plugin.manager;

import java.net.MalformedURLException;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

import org.pacos.base.event.ModuleEvent;
import org.pacos.core.component.plugin.dto.PluginDTO;
import org.pacos.core.component.plugin.manager.data.PluginDataLoader;
import org.pacos.core.component.plugin.manager.data.PluginJar;
import org.pacos.core.component.plugin.manager.data.PluginStatus;
import org.pacos.core.component.plugin.manager.type.PluginStatusEnum;
import org.pacos.core.component.session.service.ServiceListener;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationContext;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

/**
 * Coordinates plugin runtime transitions and owns their resources and cleanup.
 */
@Component
public class PluginLifecycle {

    private static final Logger LOG = LoggerFactory.getLogger(PluginLifecycle.class);

    private PluginResource pluginResource;
    private final ApplicationContext coreContext;
    private final PluginRuntimeFactory runtimeFactory;
    private final SwaggerUIConfigReload swaggerUIConfigReload;
    private final PluginState pluginState;
    private final PluginExtensionRegistry extensionRegistry = new PluginExtensionRegistry();

    private final PluginLifecycleLock lifecycleLock = new PluginLifecycleLock();

    public PluginLifecycle(SwaggerUIConfigReload swaggerUIConfigReload,
                           ApplicationContext coreContext, PluginState pluginState) {
        this.coreContext = coreContext;
        this.runtimeFactory = new PluginRuntimeFactory(coreContext);
        this.swaggerUIConfigReload = swaggerUIConfigReload;
        this.pluginState = pluginState;
    }

    void initializeResources() {
        pluginResource = new PluginResource(coreContext);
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

    private void removePluginLocked(PluginDTO pluginDTO, Runnable removeFromCatalog) {
        PluginDataLoader pluginData = pluginResource == null ? null : pluginResource.get(pluginDTO);
        RuntimeException cleanupFailure = null;

        if (pluginData != null) {
            pluginData.beginWindowShutdown();
            try {
                extensionRegistry.notifyWindowsRemoved(pluginData);
            } catch (RuntimeException exception) {
                pluginData.cancelWindowShutdown();
                throw exception;
            }
            try {
                extensionRegistry.unregister(pluginData);
            } catch (RuntimeException exception) {
                cleanupFailure = exception;
            }
            try {
                pluginResource.remove(pluginDTO);
            } catch (RuntimeException exception) {
                cleanupFailure = combineFailures(cleanupFailure, exception);
            }
            try {
                pluginData.close();
            } catch (RuntimeException exception) {
                cleanupFailure = combineFailures(cleanupFailure, exception);
            }
        }

        removeFromCatalog.run();
        if (cleanupFailure != null) {
            throw cleanupFailure;
        }
    }

    private RuntimeException combineFailures(RuntimeException current, RuntimeException next) {
        if (current == null) {
            return next;
        }
        current.addSuppressed(next);
        return current;
    }

    @Async("pluginContextExecutor")
    public CompletableFuture<Boolean> stopPlugin(PluginDTO plugin) {
        return withLifecycleLock(plugin, () -> stopPluginLocked(plugin));
    }

    @Async("pluginContextExecutor")
    public CompletableFuture<Boolean> startPlugin(PluginDTO plugin) {
        return withLifecycleLock(plugin, () -> startPluginLocked(plugin));
    }

    private CompletableFuture<Boolean> withLifecycleLock(PluginDTO plugin,
                                                         java.util.function.Supplier<CompletableFuture<Boolean>> operation) {
        return lifecycleLock.execute(plugin, operation);
    }

    private CompletableFuture<Boolean> stopPluginLocked(PluginDTO plugin) {
        if (!pluginState.canStop(plugin)) {
            return CompletableFuture.completedFuture(true);
        }

        LOG.info("Stopping plugin {}", plugin);
        PluginDataLoader pluginData = pluginResource.get(plugin);
        changePluginStatus(plugin, PluginStatusEnum.SHUTDOWN);
        if (pluginData == null) {
            changePluginStatus(plugin, PluginStatusEnum.OFF);
            swaggerUIConfigReload.removeConfiguration(plugin);
            return CompletableFuture.completedFuture(true);
        }

        pluginData.beginWindowShutdown();
        boolean windowsClosed = safeExecution(() ->
                extensionRegistry.notifyWindowsRemoved(pluginData),
                e -> LOG.error("Failed to close windows before plugin shutdown: {}", plugin, e));
        if (!windowsClosed) {
            pluginData.cancelWindowShutdown();
            changePluginStatus(plugin, PluginStatusEnum.ON);
            return CompletableFuture.completedFuture(false);
        }

        boolean stopped = true;
        try {
            stopped &= safeExecution(() -> extensionRegistry.unregister(pluginData),
                    e -> LOG.error("Failed to unregister plugin extensions: {}", plugin, e));
        } finally {
            stopped &= safeExecution(() ->
                    pluginResource.remove(plugin), e -> LOG.error("Failed to remove plugin resources: {}", plugin, e));
            stopped &= safeExecution(pluginData::close,
                    e -> LOG.error("Failed to close plugin context: {}", plugin, e));
            changePluginStatus(plugin, PluginStatusEnum.OFF);
            swaggerUIConfigReload.removeConfiguration(plugin);
            ServiceListener.notifyAll(ModuleEvent.PLUGIN_UNINSTALLED, plugin);
        }

        LOG.info("Plugin {} stopped", plugin);
        return CompletableFuture.completedFuture(stopped);
    }

    private CompletableFuture<Boolean> startPluginLocked(PluginDTO plugin) {
        PluginJar jarPath = null;
        PluginDataLoader pluginData = null;
        try {
            if (!pluginState.canRun(plugin)) {
                return CompletableFuture.completedFuture(true);
            }
            LOG.info("Initializing plugin {}", plugin.getName());
            changePluginStatus(plugin, PluginStatusEnum.INITIALIZATION);
            jarPath = new PluginJar(plugin);
            if (!jarPath.exists()) {
                boolean missing = jarPath.isMissing();
                LOG.error("Plugin JAR is {}: {}", missing ? "missing" : "unavailable", jarPath);
                jarPath.closeClassLoader();
                changePluginStatus(plugin, missing ? PluginStatusEnum.FILE_MISSING : PluginStatusEnum.ERROR);
                return CompletableFuture.completedFuture(false);
            }
            pluginData = initializePluginContext(plugin, jarPath);
            extensionRegistry.register(pluginData);

            changePluginStatus(plugin, PluginStatusEnum.ON);
            swaggerUIConfigReload.addConfiguration(plugin);
            ServiceListener.notifyAll(ModuleEvent.PLUGIN_INSTALLED, plugin);
            LOG.info("Plugin {} started", plugin);
            return CompletableFuture.completedFuture(true);
        } catch (Exception e) {
            if (pluginData != null) {
                PluginDataLoader initializedData = pluginData;
                safeExecution(() -> extensionRegistry.unregister(initializedData), e::addSuppressed);
                safeExecution(() -> pluginResource.remove(plugin), e::addSuppressed);
                safeExecution(initializedData::close, e::addSuppressed);
            } else if (jarPath != null) {
                jarPath.closeClassLoader();
            }
            changePluginStatus(plugin, PluginStatusEnum.ERROR);
            LOG.error(e.getMessage(), e);
            return CompletableFuture.completedFuture(false);
        }
    }

    private PluginDataLoader initializePluginContext(PluginDTO plugin, PluginJar pluginJar)
            throws MalformedURLException {
        ConfigurableApplicationContext pluginContext =
                runtimeFactory.createContext(pluginJar, plugin.getArtifactName());
        try {
            return pluginResource.add(plugin, pluginContext, pluginJar);
        } catch (RuntimeException e) {
            try {
                safeExecution(pluginContext::close, e::addSuppressed);
            } finally {
                pluginJar.closeClassLoader();
            }
            throw e;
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
