package org.pacos.core.component.plugin.service;

import java.io.IOException;

import org.pacos.config.property.WorkingDir;
import org.pacos.config.repository.DependencyResolverException;
import org.pacos.config.repository.PomDependencyResolver;
import org.pacos.config.repository.data.AppArtifact;
import org.pacos.config.repository.data.AppRepository;
import org.pacos.core.component.plugin.dto.PluginDTO;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Responsible for downloading artifacts and dependencies from the repository
 */
public class PluginDownloadService {

    private static final Logger LOG = LoggerFactory.getLogger(PluginDownloadService.class);

    private PluginDownloadService() {
    }

    public static PluginDTO downloadPlugin(AppRepository repository, AppArtifact artifact, PluginDTO pluginDTO) {
        try {
            pluginDTO.setRepoUrl(repository.url());
            if (artifact.isSnapshot()) {
                AppArtifact resolved = PomDependencyResolver.resolveSnapshot(artifact, repository, "jar");
                LOG.info("Downloaded plugin {}", resolved);
                return pluginDTO.forInstalledVersion(resolved.version());
            }
            artifact.getLocalFile(WorkingDir.getLibPath(), "jar", false);
            if (PomDependencyResolver.resolve(artifact, repository, "jar")) {
                LOG.info("Downloaded plugin {}", artifact);
                return pluginDTO;
            }
        } catch (DependencyResolverException | IOException failure) {
            LOG.warn("Cannot download plugin {}", artifact, failure);
        }
        pluginDTO.setErrMsg("Can't resolve jar for plugin " + artifact);
        return pluginDTO;
    }
}
