package org.pacos.core.component.plugin.service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.pacos.config.repository.DependencyResolverException;
import org.pacos.config.repository.PomDependencyResolver;
import org.pacos.config.repository.RepositoryClient;
import org.pacos.config.repository.data.AppRepository;
import org.pacos.config.repository.info.Plugin;
import org.pacos.core.component.plugin.dto.PluginDTO;
import org.pacos.core.component.plugin.service.data.PluginsToUpdate;
import org.pacos.core.component.registry.service.RegistryName;
import org.pacos.core.component.registry.service.RegistryService;
import org.pacos.core.component.repository.service.PluginRepositoryService;
import org.pacos.core.system.service.SemanticVersion;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * This class is responsible for checking and returning a list of installed plugins that can be updated.
 */
@Component
public class PluginVersionChecker {

    private static final Logger LOG = LoggerFactory.getLogger(PluginVersionChecker.class);

    private final PluginService pluginService;
    private final RegistryService registryService;
    private final PluginRepositoryService pluginRepositoryService;

    @Autowired
    public PluginVersionChecker(PluginService pluginService, RegistryService registryService,
                                PluginRepositoryService pluginRepositoryService) {
        this.pluginService = pluginService;
        this.registryService = registryService;
        this.pluginRepositoryService = pluginRepositoryService;
    }

    /**
     * Calculates the list of plugins to update. Checks only installed and enabled plugins
     */
    public PluginsToUpdate checkPluginsToUpdate() throws DependencyResolverException {
        var installed = pluginService.findEnabledPlugin().stream()
                .filter(plugin -> plugin.getRepoUrl() != null)
                .collect(Collectors.groupingBy(PluginDTO::getRepoUrl, LinkedHashMap::new, Collectors.toList()));
        Map<String, AppRepository> repositories = installed.isEmpty() ? Map.of() :
                pluginRepositoryService.findAll().stream()
                        .map(pluginRepositoryService::toAppRepository)
                        .collect(Collectors.toMap(repository -> PluginRepositoryService.normalizeUrl(repository.url()),
                                Function.identity(), (first, second) -> first));
        List<PluginDTO> updates = new ArrayList<>();
        RuntimeException failure = null;
        int successfulChecks = 0;
        for (var entry : installed.entrySet()) {
            AppRepository repository = repositories.get(entry.getKey());
            if (repository == null) {
                continue;
            }
            try {
                updates.addAll(comparePlugins(RepositoryClient.loadPluginList(repository), entry.getValue(), repository));
                successfulChecks++;
            } catch (RuntimeException exception) {
                LOG.warn("Cannot check plugin updates from {}", repository.url(), exception);
                failure = exception;
            }
        }
        if (failure != null && successfulChecks == 0) {
            throw failure;
        }
        registryService.saveRegistryImmediately(RegistryName.AVAILABLE_PLUGINS_COUNT_TO_UPDATE, updates.size());
        return new PluginsToUpdate(updates, repositories);
    }

    private static List<PluginDTO> comparePlugins(List<Plugin> plugins, List<PluginDTO> installed, AppRepository repository) {
        List<PluginDTO> updates = new ArrayList<>();
        if (plugins == null) {
            return updates;
        }
        for (Plugin plugin : plugins) {
            PluginDTO offered = new PluginDTO(plugin);
            offered.setRepoUrl(repository.url());
            List<PluginDTO> current = installed.stream().filter(offered::equalsWithoutVersion).toList();
            if (current.isEmpty()) {
                continue;
            }
            try {
                var artifact = offered.toArtifact();
                if (artifact.isSnapshot()) {
                    artifact = PomDependencyResolver.resolveSnapshotVersion(artifact, repository, "jar");
                    offered = offered.forInstalledVersion(artifact.version());
                }
                var candidate = new SemanticVersion(artifact.version());
                if (current.stream().allMatch(pluginDTO -> candidate.isNewestThan(new SemanticVersion(pluginDTO.getVersion())))) {
                    updates.add(offered);
                }
            } catch (DependencyResolverException | IllegalArgumentException failure) {
                LOG.warn("Cannot compare plugin versions for {}", plugin.toAppArtifact(), failure);
            }
        }
        return updates;
    }
}
