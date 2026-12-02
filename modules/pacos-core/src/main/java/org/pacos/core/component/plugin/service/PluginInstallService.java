package org.pacos.core.component.plugin.service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;

import org.eclipse.sisu.PostConstruct;
import org.pacos.base.event.ModuleEvent;
import org.pacos.config.property.WorkingDir;
import org.pacos.config.repository.data.AppArtifact;
import org.pacos.config.repository.data.AppRepository;
import org.pacos.core.component.plugin.domain.AppPlugin;
import org.pacos.core.component.plugin.dto.PluginDTO;
import org.pacos.core.component.plugin.manager.PluginState;
import org.pacos.core.component.plugin.repository.PacosPluginRepository;
import org.pacos.core.component.plugin.view.plugin.DownloadPluginStatus;
import org.pacos.core.component.session.service.ServiceListener;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Lazy;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PluginInstallService {
    private final PacosPluginRepository pluginRepository;
    private final PluginService pluginService;
    private final Map<PluginKey, DownloadPluginStatus> downloadStatus = new ConcurrentHashMap<>();
    private final ApplicationEventPublisher eventPublisher;
    private final PluginState pluginState;
    private final PluginFileStorageService pluginFileStorageService;
    private final PluginInstallService self;
    private final PluginUpdateService pluginUpdateService;

    @Autowired
    public PluginInstallService(PacosPluginRepository pluginRepository,
                                PluginService pluginService,
                                PluginState pluginState,
                                PluginFileStorageService pluginFileStorageService,
                                ApplicationEventPublisher eventPublisher,
                                @Lazy PluginInstallService self,
                                @Lazy PluginUpdateService pluginUpdateService) {
        this.pluginRepository = pluginRepository;
        this.pluginService = pluginService;
        this.eventPublisher = eventPublisher;
        this.pluginState = pluginState;
        this.pluginFileStorageService = pluginFileStorageService;
        this.self = self;
        this.pluginUpdateService = pluginUpdateService;
    }

    @PostConstruct
    public void init() {
        pluginService.findNotRemovedPlugin().forEach(
                plugin -> downloadStatus.put(PluginKey.from(plugin), DownloadPluginStatus.FINISHED));
    }

    @Transactional("coreTransactionManager")
    public void savePlugin(PluginDTO plugin) {
        removeOldPluginIfNecessary(plugin);
        persistPlugin(plugin);
    }

    @Transactional("coreTransactionManager")
    public void savePluginForUpdate(PluginDTO plugin) {
        persistPlugin(plugin);
    }

    private void persistPlugin(PluginDTO plugin) {
        AppPlugin pacosPlugin = new AppPlugin(plugin.getGroupId(),
                plugin.getArtifactName(), plugin.getVersion());
        pacosPlugin.setAuthor(plugin.getAuthor());
        pacosPlugin.setIcon(plugin.getIcon());
        pacosPlugin.setName(plugin.getName());
        pacosPlugin.setRepoUrl(plugin.getRepoUrl());
        pluginRepository.save(pacosPlugin);

        PluginIconExtractor.extractIcon(plugin);
        pluginState.addPlugin(plugin);
    }

    /** Downloads an App Store plugin and replaces any installed version through the update lifecycle. */
    @Async("pluginDownloadExecutor")
    public void downloadAndInstallPluginFromRemote(PluginDTO plugin, AppRepository appRepository) {
        PluginKey key = PluginKey.from(plugin);
        boolean acquired = false;
        while (!acquired) {
            DownloadPluginStatus current = downloadStatus.get(key);
            boolean staleFinishedEntry = current == DownloadPluginStatus.FINISHED
                    && !pluginState.getPlugins().contains(plugin);
            if (staleFinishedEntry) {
                downloadStatus.remove(key, DownloadPluginStatus.FINISHED);
            } else if (current != null) {
                notifyDownloadState(plugin, current);
                return;
            } else {
                acquired = downloadStatus.putIfAbsent(key, DownloadPluginStatus.DOWNLOADING) == null;
            }
        }

        try {
            notifyDownloadState(plugin, DownloadPluginStatus.DOWNLOADING);
            plugin.setErrMsg(null);
            AppArtifact artifact = new AppArtifact(plugin.getGroupId(), plugin.getArtifactName(), plugin.getVersion());
            PluginDownloadService.downloadPlugin(appRepository, artifact, plugin);

            if (plugin.getErrMsg() == null) {
                installDownloadedPlugin(plugin, key);
            } else {
                downloadStatus.remove(key);
                notifyDownloadState(plugin, DownloadPluginStatus.ERROR);
            }
        } catch (RuntimeException e) {
            downloadStatus.remove(key);
            plugin.setErrMsg("Could not install " + plugin.getArtifactName() + " " + plugin.getVersion());
            notifyDownloadState(plugin, DownloadPluginStatus.ERROR);
            throw e;
        }
    }

    private void installDownloadedPlugin(PluginDTO plugin, PluginKey key) {
        List<PluginDTO> installed = pluginService.findByArtifactNameAndGroupId(
                plugin.getArtifactName(), plugin.getGroupId());
        List<PluginDTO> previousVersions = Stream.concat(installed.stream(), pluginState.getPlugins().stream())
                .filter(plugin::equalsWithoutVersion)
                .filter(previous -> !previous.equals(plugin))
                .distinct()
                .toList();
        downloadStatus.put(key, DownloadPluginStatus.INSTALLING);
        notifyDownloadState(plugin, DownloadPluginStatus.INSTALLING);
        if (previousVersions.isEmpty()) {
            persistDownloadedPlugin(plugin);
            eventPublisher.publishEvent(new PluginStartRequestedEvent(plugin));
        } else {
            pluginUpdateService.replacePlugin(plugin, previousVersions);
        }
        downloadStatus.put(key, DownloadPluginStatus.FINISHED);
    }

    private void persistDownloadedPlugin(PluginDTO plugin) {
        try {
            self.savePlugin(plugin);
        } catch (RuntimeException persistenceFailure) {
            cleanupDownloadedArtifact(plugin, persistenceFailure);
            throw persistenceFailure;
        }
    }

    public boolean isInstallationInProgress() {
        return downloadStatus.containsValue(DownloadPluginStatus.DOWNLOADING)
                || downloadStatus.containsValue(DownloadPluginStatus.INSTALLING);
    }

    private record PluginKey(String groupId, String artifactName, String version) {
        private static PluginKey from(PluginDTO plugin) {
            return new PluginKey(plugin.getGroupId(), plugin.getArtifactName(), plugin.getVersion());
        }
    }

    void cleanupDownloadedArtifact(PluginDTO plugin, RuntimeException originalFailure) {
        try {
            Path libRoot = WorkingDir.getLibPath().toAbsolutePath().normalize();
            Path artifactPath = libRoot.resolve(plugin.toArtifact().getJarPath()).normalize();
            if (!artifactPath.startsWith(libRoot)) {
                throw new IOException("Plugin artifact path escapes the library directory");
            }
            Path realLibRoot = libRoot.toRealPath();
            Path realArtifactParent = artifactPath.getParent().toRealPath();
            if (!realArtifactParent.startsWith(realLibRoot)) {
                throw new IOException("Plugin artifact path resolves outside the library directory");
            }
            Files.deleteIfExists(artifactPath);
        } catch (IOException | RuntimeException cleanupFailure) {
            originalFailure.addSuppressed(cleanupFailure);
        }
    }

    private void notifyDownloadState(PluginDTO plugin, DownloadPluginStatus status) {
        ServiceListener.notifyAll(ModuleEvent.PLUGIN_DOWNLOAD_STATE_CHANGED, new PluginDownloadState(plugin, status));
    }

    public void storePluginFile(UploadedPluginInfo pluginInfo) throws IOException {
        pluginFileStorageService.storePluginFile(pluginInfo);
    }

    private void removeOldPluginIfNecessary(PluginDTO plugin) {
        List<AppPlugin> oldPlugins = pluginRepository.
                findByArtifactNameAndGroupId(plugin.getArtifactName(), plugin.getGroupId());
        oldPlugins.forEach(pluginService::removePlugin);
    }
}
