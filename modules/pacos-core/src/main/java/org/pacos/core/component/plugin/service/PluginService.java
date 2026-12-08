package org.pacos.core.component.plugin.service;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.util.List;
import java.util.Objects;

import org.pacos.base.exception.PacosException;
import org.pacos.config.property.WorkingDir;
import org.pacos.config.repository.data.AppArtifact;
import org.pacos.core.component.plugin.domain.AppPlugin;
import org.pacos.core.component.plugin.dto.PacosPluginDTOMapper;
import org.pacos.core.component.plugin.dto.PluginDTO;
import org.pacos.core.component.plugin.manager.PluginState;
import org.pacos.core.component.plugin.repository.PacosPluginRepository;
import org.pacos.core.system.service.SemanticVersion;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Manages persisted plugin catalog entries and archives; runtime removal must precede deletion. */
@Service
public class PluginService {

    private static final Logger LOG = LoggerFactory.getLogger(PluginService.class);
    private final PacosPluginRepository pluginRepository;
    private final PluginState pluginState;


    @Autowired
    public PluginService(PacosPluginRepository pluginRepository, PluginState pluginState) {
        this.pluginRepository = pluginRepository;
        this.pluginState = pluginState;
    }


    public List<PluginDTO> findAll() {
        return pluginRepository.findAll().stream().map(PacosPluginDTOMapper::map)
                .toList();
    }

    public void disablePlugin(PluginDTO pluginDTO) {
        LOG.info("Disable plugin {}", pluginDTO);
        AppPlugin plugin = loadPluginWithoutVersion(pluginDTO, false);
        pluginDTO.setDisabled(true);
        plugin.setDisabled(true);
        pluginRepository.save(plugin);
    }

    public void enablePlugin(PluginDTO pluginDTO) {
        LOG.info("Enable plugin {}", pluginDTO);
        AppPlugin plugin = loadPluginWithoutVersion(pluginDTO, true);
        pluginDTO.setDisabled(false);
        plugin.setDisabled(false);
        pluginRepository.save(plugin);
    }

    @Transactional("coreTransactionManager")
    public void removePlugin(PluginDTO pluginDTO) {
        LOG.info("Remove plugin {}", pluginDTO);
        pluginState.getPlugins().stream()
                .filter(pluginDTO::equalsWithoutVersion)
                .forEach(this::requireInactive);
        List<AppPlugin> plugins = pluginRepository.findByArtifactNameAndGroupId(
                pluginDTO.getArtifactName(), pluginDTO.getGroupId());
        pluginRepository.deleteAll(plugins);

        plugins.forEach(plugin -> {
            AppArtifact artifact = new AppArtifact(plugin.getGroupId(), plugin.getArtifactName(), plugin.getVersion());
            try {
                Files.deleteIfExists(WorkingDir.getLibPath().resolve(artifact.getJarPath()));
                LOG.info("Plugin file has been deleted {}", artifact.getJarPath());
            } catch (IOException exception) {
                throw new UncheckedIOException("Failed to delete plugin archive " + artifact.getJarPath(), exception);
            }
        });
    }

    @Transactional("coreTransactionManager")
    public void removePluginVersion(PluginDTO pluginDTO) {
        requireInactive(pluginDTO);
        List<AppPlugin> matchingPlugins = pluginRepository
                .findByArtifactNameAndGroupId(pluginDTO.getArtifactName(), pluginDTO.getGroupId())
                .stream()
                .filter(plugin -> Objects.equals(plugin.getVersion(), pluginDTO.getVersion()))
                .toList();
        pluginRepository.deleteAll(matchingPlugins);

        AppArtifact artifact = new AppArtifact(
                pluginDTO.getGroupId(), pluginDTO.getArtifactName(), pluginDTO.getVersion());
        try {
            Files.deleteIfExists(WorkingDir.getLibPath().resolve(artifact.getJarPath()));
        } catch (IOException exception) {
            throw new UncheckedIOException("Failed to delete plugin archive " + artifact.getJarPath(), exception);
        }
    }

    @Transactional("coreTransactionManager")
    public void removePlugin(AppPlugin plugin) {
        requireInactive(PacosPluginDTOMapper.map(plugin));
        LOG.info("Remove plugin {}", plugin);
        pluginRepository.delete(plugin);
    }

    private void requireInactive(PluginDTO plugin) {
        if (pluginState.canStop(plugin)) {
            throw new IllegalStateException("Plugin runtime must be stopped before catalog or archive deletion: "
                    + plugin.toArtifact());
        }
    }

    private AppPlugin loadPluginWithoutVersion(PluginDTO pluginDTO, boolean disabled) {
        return pluginRepository.findByGroupIdAndArtifactNameAndDisabled(pluginDTO.getGroupId(), pluginDTO.getArtifactName(), disabled)
                .orElseThrow(() -> new PacosException("Plugin doesn't exists " + pluginDTO));
    }

    @Transactional("coreTransactionManager")
    public void disablePluginWithDifferentMajorVersion(SemanticVersion newVersion) {
        pluginRepository.disableAllPluginsWhereVersionIsNotLike(newVersion.getMajorVersion() + ".%");
    }

    public List<PluginDTO> findEnabledPlugin() {
        return pluginRepository.findAllByDisabled(false).stream().map(PacosPluginDTOMapper::map).toList();
    }

    public List<PluginDTO> findNotRemovedPlugin() {
        return pluginRepository.findAllByRemoved(false).stream().map(PacosPluginDTOMapper::map).toList();
    }

    public List<PluginDTO> findByArtifactNameAndGroupId(String artifactName, String groupId) {
        return pluginRepository.findByArtifactNameAndGroupId(artifactName, groupId)
                .stream().map(PacosPluginDTOMapper::map).toList();
    }
}
