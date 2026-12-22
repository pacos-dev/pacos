package org.pacos.core.component.plugin.service;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CompletionException;
import java.util.stream.Stream;

import org.pacos.core.component.plugin.dto.PluginDTO;
import org.pacos.core.component.plugin.manager.PluginManager;
import org.pacos.core.component.plugin.manager.PluginManager.ArtifactOperations;
import org.pacos.core.component.plugin.manager.PluginState;
import org.pacos.core.component.plugin.manager.type.PluginStatusEnum;
import org.pacos.core.component.plugin.service.data.PluginUpdateResult;
import org.pacos.core.component.plugin.service.data.PluginsToUpdate;
import org.pacos.core.system.service.SemanticVersion;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
public class PluginUpdateService {

    private static final Logger LOG = LoggerFactory.getLogger(PluginUpdateService.class);

    private final PluginInstallService pluginInstallService;
    private final PluginManager pluginManager;
    private final PluginService pluginService;
    private final PluginState pluginState;

    @Autowired
    public PluginUpdateService(PluginInstallService pluginInstallService,
                               PluginManager pluginManager,
                               PluginService pluginService,
                               PluginState pluginState) {
        this.pluginInstallService = pluginInstallService;
        this.pluginManager = pluginManager;
        this.pluginService = pluginService;
        this.pluginState = pluginState;
    }

    public PluginUpdateResult updatePlugins(PluginsToUpdate pluginToUpdate) {
        List<PluginDTO> updatedPlugins = new ArrayList<>();
        List<PluginDTO> failedPlugins = new ArrayList<>();

        for (PluginDTO requestedPlugin : pluginToUpdate.plugins()) {
            processRequestedPlugin(pluginToUpdate, requestedPlugin, updatedPlugins, failedPlugins);
        }
        return new PluginUpdateResult(updatedPlugins, failedPlugins);
    }

    private void processRequestedPlugin(PluginsToUpdate request, PluginDTO requestedPlugin,
                                        List<PluginDTO> updatedPlugins, List<PluginDTO> failedPlugins) {
        PluginDTO downloadedPlugin = downloadPlugin(request, requestedPlugin, failedPlugins);
        if (downloadedPlugin == null || downloadedPlugin.getErrMsg() != null) {
            LOG.warn("Plugin update stopped during download for {}: {}", requestedPlugin.toArtifact(),
                    requestedPlugin.getErrMsg());
            if (downloadedPlugin != null && !failedPlugins.contains(downloadedPlugin)) {
                failedPlugins.add(downloadedPlugin);
            }
            return;
        }

        try {
            List<PluginDTO> previousVersions = pluginService.findByArtifactNameAndGroupId(
                    downloadedPlugin.getArtifactName(), downloadedPlugin.getGroupId());
            replacePlugin(downloadedPlugin, previousVersions);
            updatedPlugins.add(downloadedPlugin);
        } catch (RuntimeException exception) {
            LOG.error("Failed to replace plugin {}", downloadedPlugin.toArtifact(), exception);
            failedPlugins.add(downloadedPlugin);
        }
    }

    private PluginDTO downloadPlugin(PluginsToUpdate request, PluginDTO requestedPlugin,
                                     List<PluginDTO> failedPlugins) {
        try {
            boolean sameVersionInstalled = pluginService
                    .findByArtifactNameAndGroupId(requestedPlugin.getArtifactName(), requestedPlugin.getGroupId())
                    .stream()
                    .anyMatch(installed -> Objects.equals(installed.getVersion(), requestedPlugin.getVersion()));
            if (sameVersionInstalled && (!requestedPlugin.toArtifact().isSnapshot()
                    || requestedPlugin.toArtifact().isTimestampedSnapshot())) {
                requestedPlugin.setErrMsg("The requested plugin version is already installed");
                failedPlugins.add(requestedPlugin);
                return null;
            }

            var repository = request.repositoryFor(requestedPlugin);
            if (repository == null) {
                requestedPlugin.setErrMsg("Plugin source repository is not configured");
                failedPlugins.add(requestedPlugin);
                return null;
            }
            PluginDTO downloaded = PluginDownloadService.downloadPlugin(
                    repository, requestedPlugin.toArtifact(), requestedPlugin);
            if (downloaded == null) {
                requestedPlugin.setErrMsg("Plugin download returned no result");
                failedPlugins.add(requestedPlugin);
            } else if (downloaded.getErrMsg() != null) {
                failedPlugins.add(downloaded);
            }
            if (downloaded != null && downloaded.getErrMsg() == null) {
                downloaded.setRepoUrl(requestedPlugin.getRepoUrl());
            }
            return downloaded;
        } catch (RuntimeException exception) {
            LOG.error("Failed to download plugin {}", requestedPlugin, exception);
            requestedPlugin.setErrMsg("Plugin download failed");
            failedPlugins.add(requestedPlugin);
            return null;
        }
    }

    /** Keeps earlier versions available for rollback until the downloaded replacement starts. */
    void replacePlugin(PluginDTO newPlugin, List<PluginDTO> oldPlugins) {
        try {
            pluginManager.executeArtifactOperation(newPlugin, operations -> {
                List<PluginDTO> installed = Stream.concat(
                        pluginService.findByArtifactNameAndGroupId(newPlugin.getArtifactName(), newPlugin.getGroupId()).stream(),
                        pluginState.getPlugins().stream().filter(newPlugin::equalsWithoutVersion))
                        .distinct().toList();
                if (installed.contains(newPlugin)) {
                    if (newPlugin.toArtifact().isSnapshot()) {
                        return;
                    }
                    throw new IllegalStateException("Replacement version is already installed: " + newPlugin);
                }
                if (newPlugin.toArtifact().isSnapshot()) {
                    var candidate = new SemanticVersion(newPlugin.getVersion());
                    if (installed.stream().anyMatch(current -> !candidate.isNewestThan(new SemanticVersion(current.getVersion())))) {
                        throw new IllegalStateException("Snapshot replacement is not newer than the installed version: " + newPlugin);
                    }
                }
                List<PluginDTO> currentOldPlugins = Stream.concat(oldPlugins.stream(), installed.stream())
                        .filter(plugin -> !plugin.equals(newPlugin))
                        .filter(plugin -> installed.contains(plugin) || pluginState.getState(plugin) != null)
                        .distinct().toList();
                List<PluginSnapshot> previousStates = snapshotOldPlugins(currentOldPlugins);
                stopAndRemoveOldPlugins(currentOldPlugins, previousStates, operations);
                installAndStartNewPlugin(newPlugin, previousStates, operations);
                removeOldVersions(currentOldPlugins);
            }).join();
        } catch (CompletionException failure) {
            if (failure.getCause() instanceof RuntimeException cause) {
                throw cause;
            }
            throw failure;
        }
    }

    private List<PluginSnapshot> snapshotOldPlugins(List<PluginDTO> oldPlugins) {
        return oldPlugins.stream()
                .map(plugin -> new PluginSnapshot(plugin, pluginState.getState(plugin)))
                .toList();
    }

    private void stopAndRemoveOldPlugins(List<PluginDTO> oldPlugins, List<PluginSnapshot> previousStates,
                                         ArtifactOperations operations) {
        try {
            for (PluginDTO oldPlugin : oldPlugins) {
                if (!operations.stop(oldPlugin)) {
                    throw new IllegalStateException("Plugin could not be stopped: " + oldPlugin);
                }
            }
            for (PluginDTO oldPlugin : oldPlugins) {
                if (!pluginState.canRun(oldPlugin)) {
                    throw new IllegalStateException("Plugin is not in a removable state: " + oldPlugin);
                }
            }
            oldPlugins.forEach(operations::remove);
        } catch (RuntimeException exception) {
            restoreOldPlugins(previousStates, exception, operations);
            throw exception;
        }
    }

    private void installAndStartNewPlugin(PluginDTO newPlugin, List<PluginSnapshot> previousStates,
                                          ArtifactOperations operations) {
        try {
            persistUpdatedPlugin(newPlugin);
            if (!operations.start(newPlugin)) {
                throw new IllegalStateException("Updated plugin could not be started: " + newPlugin);
            }
        } catch (RuntimeException exception) {
            if (cleanupFailedUpdate(newPlugin, exception, operations)) {
                restoreOldPlugins(previousStates, exception, operations);
            } else {
                previousStates.forEach(snapshot -> restorePluginRegistration(snapshot, exception));
                LOG.error("Replacement runtime retained after failed cleanup; refusing to restart old versions: {}",
                        newPlugin.toArtifact());
            }
            throw exception;
        }
    }

    private void persistUpdatedPlugin(PluginDTO plugin) {
        try {
            pluginInstallService.savePluginForUpdate(plugin);
        } catch (RuntimeException persistenceFailure) {
            pluginInstallService.cleanupDownloadedArtifact(plugin, persistenceFailure);
            throw persistenceFailure;
        }
    }

    private boolean cleanupFailedUpdate(PluginDTO newPlugin, RuntimeException originalFailure,
                                        ArtifactOperations operations) {
        try {
            operations.remove(newPlugin);
        } catch (RuntimeException cleanupException) {
            originalFailure.addSuppressed(cleanupException);
            // Do not delete the archive/catalog of a context that refused unload.
            return false;
        }
        try {
            pluginService.removePluginVersion(newPlugin);
        } catch (RuntimeException cleanupException) {
            originalFailure.addSuppressed(cleanupException);
        }
        return true;
    }

    private void removeOldVersions(List<PluginDTO> oldPlugins) {
        for (PluginDTO oldPlugin : oldPlugins) {
            try {
                pluginService.removePluginVersion(oldPlugin);
            } catch (RuntimeException cleanupException) {
                LOG.error("Updated plugin is running, but old version cleanup failed for {}", oldPlugin,
                        cleanupException);
            }
        }
    }

    private void restoreOldPlugins(List<PluginSnapshot> previousStates, RuntimeException originalFailure,
                                   ArtifactOperations operations) {
        previousStates.forEach(snapshot -> restorePluginRegistration(snapshot, originalFailure));
        previousStates.stream()
                .filter(this::wasRunning)
                .forEach(snapshot -> restartPlugin(snapshot, originalFailure, operations));
    }

    private void restorePluginRegistration(PluginSnapshot snapshot, RuntimeException originalFailure) {
        PluginDTO plugin = snapshot.plugin();
        PluginStatusEnum previousState = snapshot.state();
        if (previousState == null) {
            return;
        }
        try {
            if (pluginState.getState(plugin) == PluginStatusEnum.STOP_FAILED) {
                return;
            }
            if (pluginState.getState(plugin) == null) {
                pluginManager.addPlugin(plugin);
            }
            if (!wasRunning(snapshot)) {
                pluginState.setState(plugin, previousState == PluginStatusEnum.STOP_FAILED
                        ? PluginStatusEnum.OFF : previousState);
            }
        } catch (RuntimeException restoreFailure) {
            originalFailure.addSuppressed(restoreFailure);
        }
    }

    private boolean wasRunning(PluginSnapshot snapshot) {
        return snapshot.state() == PluginStatusEnum.ON
                || snapshot.state() == PluginStatusEnum.INITIALIZATION;
    }

    private void restartPlugin(PluginSnapshot snapshot, RuntimeException originalFailure, ArtifactOperations operations) {
        try {
            if (pluginState.getState(snapshot.plugin()) == PluginStatusEnum.STOP_FAILED) {
                return;
            }
            if (pluginState.getState(snapshot.plugin()) == null) {
                throw new IllegalStateException(
                        "Plugin was not registered during rollback: " + snapshot.plugin());
            }
            if (!operations.start(snapshot.plugin())) {
                throw new IllegalStateException(
                        "Could not restore plugin after failed update: " + snapshot.plugin());
            }
        } catch (RuntimeException restoreFailure) {
            originalFailure.addSuppressed(restoreFailure);
        }
    }

    private record PluginSnapshot(PluginDTO plugin, PluginStatusEnum state) {
    }
}
