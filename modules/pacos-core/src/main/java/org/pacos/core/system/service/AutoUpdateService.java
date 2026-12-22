package org.pacos.core.system.service;

import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;

import org.pacos.base.event.ModuleEvent;
import org.pacos.config.repository.data.ModuleConfiguration;
import org.pacos.core.component.plugin.event.CheckAvailableSystemUpdateEvent;
import org.pacos.core.component.plugin.service.PluginUpdateService;
import org.pacos.core.component.plugin.service.PluginVersionChecker;
import org.pacos.core.component.plugin.service.data.PluginUpdateResult;
import org.pacos.core.component.plugin.service.data.PluginsToUpdate;
import org.pacos.core.component.registry.proxy.RegistryProxy;
import org.pacos.core.component.registry.service.RegistryName;
import org.pacos.core.component.session.service.ServiceListener;
import org.pacos.core.system.event.RestartSystemEvent;
import org.pacos.core.system.service.data.SystemUpdateResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

@Service
public class AutoUpdateService {

    private static final Logger LOG = LoggerFactory.getLogger(AutoUpdateService.class);
    private final SystemUpdateService systemUpdateService;
    private final PluginVersionChecker pluginVersionChecker;
    private final RegistryProxy registryProxy;
    private final PluginUpdateService pluginUpdateService;
    private final AtomicReference<String> activeOperation = new AtomicReference<>();
    private final Executor downloadExecutor;

    @Autowired
    public AutoUpdateService(SystemUpdateService systemUpdateService, PluginVersionChecker pluginVersionChecker, RegistryProxy registryProxy, PluginUpdateService pluginUpdateService,
            @Qualifier("pluginDownloadExecutor") Executor downloadExecutor) {
        this.systemUpdateService = systemUpdateService;
        this.pluginVersionChecker = pluginVersionChecker;
        this.registryProxy = registryProxy;
        this.pluginUpdateService = pluginUpdateService;
        this.downloadExecutor = downloadExecutor;
    }

    /**
     * Update the whole system. If force is set, the registry configuration is not taken in to consideration
     * and major-version updates may be applied manually.
     */
    public Optional<SystemUpdateResult> updateSystem(boolean force) {
        LOG.info("Checking for available changes..");
        ModuleConfiguration systemConfiguration = CheckAvailableSystemUpdateEvent.fireEvent(registryProxy);
        registryProxy.saveRegistry(RegistryName.LAST_UPDATE_CHECK_TIME, System.currentTimeMillis());
        LOG.info("System to update: {}", registryProxy.isSystemToUpdate());
        boolean autoUpdateEnabled = registryProxy.readBoolean(RegistryName.AUTO_UPDATE_ENABLED, false);
        if (autoUpdateEnabled || force) {
            if (!force && isMajorVersionChange(systemConfiguration.version())) {
                String installedVersion = registryProxy.readRegistryOrDefault(RegistryName.SYSTEM_VERSION, "1.0");
                LOG.warn("Skipping automatic system update from {} to {} because major versions differ. " +
                        "Apply this update manually after reviewing compatibility.",
                        installedVersion, systemConfiguration.version());
                return Optional.empty();
            }
            return Optional.of(updateSystem(systemConfiguration));
        } else {
            LOG.info("Auto update disabled. Skipping update.");
        }
        return Optional.empty();
    }

    private boolean isMajorVersionChange(String availableVersion) {
        String installedVersion = registryProxy.readRegistryOrDefault(RegistryName.SYSTEM_VERSION, "1.0");
        return !new SemanticVersion(installedVersion).isTheSameMajor(new SemanticVersion(availableVersion));
    }

    /** Runs system artifact preparation on the shared download executor. */
    public CompletableFuture<Optional<SystemUpdateResult>> updateSystemInBackground(boolean force) {
        return submit("Downloading and preparing system update…", () -> updateSystem(force));
    }

    /** Completes the manual update and requests restart on the worker, independently of any UI. */
    public CompletableFuture<ManualUpdateOutcome> updateAndRestartSystemInBackground() {
        return submit("Updating and restarting system…", () -> {
            if (updateSystem(true).filter(SystemUpdateResult::isToUpdate).isEmpty()) {
                return ManualUpdateOutcome.NO_UPDATE;
            }
            ServiceListener.notifyAll(ModuleEvent.RESTART_REQUIRED, null);
            return RestartSystemEvent.fireEvent()
                    ? ManualUpdateOutcome.RESTART_REQUESTED : ManualUpdateOutcome.RESTART_FAILED;
        });
    }

    /** Checks repository availability without blocking the UI session. */
    public CompletableFuture<Boolean> checkIfUpdateAvailableInBackground() {
        return submit("Checking available updates…", this::checkIfUpdateAvailable);
    }

    /** Shares the App Store's download executor so competing updates run in order. */
    public CompletableFuture<Optional<PluginUpdateResult>> updatePluginsInBackground(boolean force) {
        return submit("Downloading and updating plugins…", () -> updatePlugins(force));
    }

    /** Returns the current queued or running update operation, if any. */
    public Optional<String> getActiveOperation() {
        return Optional.ofNullable(activeOperation.get());
    }

    <T> CompletableFuture<T> submit(String operation, Supplier<T> action) {
        if (!activeOperation.compareAndSet(null, operation)) {
            return CompletableFuture.failedFuture(new IllegalStateException("Another update operation is already in progress"));
        }
        try {
            return CompletableFuture.supplyAsync(action, downloadExecutor)
                    .whenComplete((value, failure) -> activeOperation.set(null)).copy();
        } catch (RuntimeException failure) {
            activeOperation.set(null);
            return CompletableFuture.failedFuture(failure);
        }
    }

    /** Checks for and applies plugin updates synchronously. UI callers use the background entry point. */
    public Optional<PluginUpdateResult> updatePlugins(boolean force) {
        LOG.info("Checking plugins to update");
        PluginsToUpdate pluginsToUpdate = pluginVersionChecker.checkPluginsToUpdate();
        registryProxy.saveRegistry(RegistryName.LAST_UPDATE_CHECK_TIME, System.currentTimeMillis());
        LOG.info("Plugins to update: {}", !pluginsToUpdate.plugins().isEmpty());
        boolean autoUpdateEnabled = registryProxy.readBoolean(RegistryName.AUTO_UPDATE_PLUGIN_ENABLED, false);

        if (autoUpdateEnabled || force) {
            PluginUpdateResult result = updatePlugins(pluginsToUpdate);
            return Optional.of(result);
        } else {
            LOG.info("Auto update plugin disabled. Skipping update.");
        }
        return Optional.empty();
    }

    SystemUpdateResult updateSystem(ModuleConfiguration systemConfiguration) {
        LOG.info("Start updating the system...");
        return systemUpdateService.updateSystem(systemConfiguration);
    }

    PluginUpdateResult updatePlugins(PluginsToUpdate pluginsToUpdate) {
        LOG.info("Start updating plugins...");
        PluginUpdateResult pluginUpdateResult = pluginUpdateService.updatePlugins(pluginsToUpdate);
        LOG.info("{}", pluginUpdateResult);
        if (!pluginUpdateResult.updated().isEmpty()) {
            registryProxy.saveRegistry(RegistryName.AVAILABLE_PLUGINS_COUNT_TO_UPDATE, pluginUpdateResult.failed().size());
            registryProxy.saveRegistry(RegistryName.LAST_UPDATE_TIME, System.currentTimeMillis());
        }
        return pluginUpdateResult;
    }

    public boolean checkIfUpdateAvailable() {
        boolean pluginsAvailable = false;
        boolean systemAvailable = false;
        RuntimeException failure = null;
        try {
            pluginsAvailable = !pluginVersionChecker.checkPluginsToUpdate().plugins().isEmpty();
        } catch (RuntimeException exception) {
            LOG.error("Plugin update check failed", exception);
            failure = exception;
        }
        try {
            CheckAvailableSystemUpdateEvent.fireEvent(registryProxy);
            systemAvailable = registryProxy.isSystemToUpdate();
        } catch (RuntimeException exception) {
            LOG.error("System update check failed", exception);
            if (failure == null) {
                failure = exception;
            }
        }
        if (failure != null && !pluginsAvailable && !systemAvailable) {
            throw failure;
        }
        return pluginsAvailable || systemAvailable;
    }
}
