package org.pacos.core.component.installer.service;

import org.pacos.base.session.UserDTO;
import org.pacos.core.component.installer.settings.InstallerSettings;
import org.pacos.core.component.plugin.proxy.PluginProxy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Coordinates the final installation steps and configures the initial user. */
@Service
public class InstallerService {

    private static final Logger LOG = LoggerFactory.getLogger(InstallerService.class);

    private final RegistryConfiguration registryConfiguration;
    private final UserConfiguration userConfiguration;
    private final DockConfiguration dockConfiguration;
    private final PluginProxy pluginProxy;
    private final TransactionTemplate transaction;

    @Autowired
    public InstallerService(RegistryConfiguration registryConfiguration,
                            UserConfiguration userConfiguration,
                            DockConfiguration dockConfiguration,
                            PluginProxy pluginProxy,
                            @Qualifier("coreTransactionManager") PlatformTransactionManager transactionManager) {
        this.registryConfiguration = registryConfiguration;
        this.userConfiguration = userConfiguration;
        this.dockConfiguration = dockConfiguration;
        this.pluginProxy = pluginProxy;
        this.transaction = new TransactionTemplate(transactionManager);
    }

    /** Returns the plugin proxy used by the installer UI. */
    public PluginProxy getPluginProxy() {
        return pluginProxy;
    }

    /**
     * Configures the registry, initial user and default dock, then marks PacOS as installed.
     *
     * @param settings validated installation settings
     * @param progressUpdateListener receives installation progress updates
     * @return {@code true} when installation completes
     * @throws IllegalStateException when the initial user account cannot be resolved
     */
    public synchronized boolean configure(InstallerSettings settings, ProgressUpdateListener progressUpdateListener) {
        transaction.executeWithoutResult(status -> {
            if (!registryConfiguration.isInstalled()) {
                provision(settings, progressUpdateListener);
            }
        });
        try {
            progressUpdateListener.progressChanged(1);
        } catch (RuntimeException failure) {
            LOG.warn("Installation completed but final progress notification failed", failure);
        }
        return true;
    }

    private void provision(InstallerSettings settings, ProgressUpdateListener progressUpdateListener) {
        LOG.info("[IN_PROGRESS] - Database installation");
        progressUpdateListener.progressChanged(0.65);
        LOG.info("[DONE] - Database installation");

        LOG.info("[IN_PROGRESS] - Registry configuration");
        registryConfiguration.configure(settings);
        progressUpdateListener.progressChanged(0.70);
        LOG.info("[DONE] - Registry configuration");

        LOG.info("[IN_PROGRESS] - User configuration");
        UserDTO user = userConfiguration.configure(settings);
        if (user == null) {
            throw new IllegalStateException("Initial account could not be resolved");
        }
        dockConfiguration.configure(user);
        progressUpdateListener.progressChanged(0.95);
        LOG.info("[DONE] - User configuration");

        registryConfiguration.markAsInstalled();
    }
}
