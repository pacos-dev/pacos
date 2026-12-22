package org.pacos.core.component.plugin.service.data;

import java.util.List;
import java.util.Map;

import org.pacos.config.repository.data.AppRepository;
import org.pacos.core.component.plugin.dto.PluginDTO;

public record PluginsToUpdate(List<PluginDTO> plugins, Map<String, AppRepository> repositories) {

    public PluginsToUpdate {
        plugins = List.copyOf(plugins);
        repositories = Map.copyOf(repositories);
    }

    public AppRepository repositoryFor(PluginDTO plugin) {
        return plugin.getRepoUrl() == null ? null : repositories.get(plugin.getRepoUrl());
    }
}
