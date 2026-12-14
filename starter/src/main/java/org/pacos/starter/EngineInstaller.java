package org.pacos.starter;

import javax.sql.DataSource;
import java.nio.file.Files;
import java.util.List;

import org.pacos.config.jdbc.ModuleJDBCService;
import org.pacos.config.jdbc.PacosJdbcService;
import org.pacos.config.property.ApplicationProperties;
import org.pacos.config.property.PropertyName;
import org.pacos.config.property.WorkingDir;
import org.pacos.config.repository.PomDependencyResolver;
import org.pacos.config.repository.RepositoryClient;
import org.pacos.config.repository.data.AppArtifact;
import org.pacos.config.repository.data.ModuleConfiguration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

final class EngineInstaller {
    private static final Logger LOG = LoggerFactory.getLogger(EngineInstaller.class);

    private final ModuleJDBCService moduleInfoJdbcService;
    private final PacosJdbcService pacosJdbcService;

    EngineInstaller(DataSource dataSource) {
        this.moduleInfoJdbcService = new ModuleJDBCService(dataSource);
        this.pacosJdbcService = new PacosJdbcService(dataSource);
    }

    AppArtifact loadInstalledEngine() {
        return moduleInfoJdbcService.loadEngineModule();
    }

    void initializeDatabaseIfNotExists() {
        if (!moduleInfoJdbcService.tableExists()) {
            LOG.info("Installing database.....");
            pacosJdbcService.initDatabase();
        }
    }

    boolean isValidInstallation() {
        AppArtifact engineArtifact = moduleInfoJdbcService.loadEngineModule();
        return engineArtifact != null && missingArtifacts(engineArtifact).isEmpty();
    }

    private List<AppArtifact> missingArtifacts(AppArtifact engineArtifact) {
        List<AppArtifact> pacosResources = moduleInfoJdbcService.loadActiveModules();
        pacosResources.add(engineArtifact);
        return pacosResources.stream()
                .filter(artifact -> !Files.isRegularFile(WorkingDir.getLibPath().resolve(artifact.getJarPath())))
                .toList();
    }

    AppArtifact getEngineArtifact() {
        initializeDatabaseIfNotExists();

        String installedVersion = moduleInfoJdbcService.getInstalledSystemVersion();
        AppArtifact engineArtifact = moduleInfoJdbcService.loadEngineModule();
        if (engineArtifact != null) {
            List<AppArtifact> missing = missingArtifacts(engineArtifact);
            if (!missing.isEmpty()) {
                LOG.warn("Restoring missing artifacts for the active module configuration: {}", missing);
                PomDependencyResolver.resolve(missing);
            }
            return engineArtifact;
        }
        String versionToInstall = installedVersion != null && !"null".equals(installedVersion)
                ? installedVersion
                : ApplicationProperties.get().getProperty(PropertyName.VERSION.getPropertyName());
        return downloadPacos(versionToInstall);
    }

    private AppArtifact downloadPacos(String pacosVersion) {
        LOG.info("Starting installation process. This may take a few minutes. Please wait......");
        ModuleConfiguration currentModuleConfiguration = RepositoryClient.getModuleConfiguration(pacosVersion);

        AppArtifact engine = currentModuleConfiguration.modules().stream()
                .filter(module -> module.artifactName().equals("engine")
                        && module.groupId().equals("org.pacos"))
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("PacOS engine not found in module manifest"));

        if (currentModuleConfiguration.modules().stream().anyMatch(AppArtifact::isSnapshot)) {
            List<AppArtifact> resolved = PomDependencyResolver.resolveModules(currentModuleConfiguration.modules());
            currentModuleConfiguration = new ModuleConfiguration(currentModuleConfiguration.version(), resolved);
            engine = resolved.stream()
                    .filter(module -> module.groupId().equals("org.pacos") && module.artifactName().equals("engine"))
                    .findFirst().orElseThrow();
        } else {
            PomDependencyResolver.resolve(currentModuleConfiguration.modules());
        }
        moduleInfoJdbcService.saveInstallation(currentModuleConfiguration);
        return engine;
    }
}
