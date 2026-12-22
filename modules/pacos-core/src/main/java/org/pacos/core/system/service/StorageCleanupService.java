package org.pacos.core.system.service;

import javax.sql.DataSource;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

import org.pacos.base.session.UserSession;
import org.pacos.config.jdbc.ModuleJDBCService;
import org.pacos.config.property.WorkingDir;
import org.pacos.config.repository.data.AppArtifact;
import org.pacos.core.component.plugin.dto.PluginDTO;
import org.pacos.core.component.plugin.proxy.PluginProxy;
import org.pacos.core.component.security.SystemPermissions;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/** Coordinates explicit library cleanup with platform and plugin updates. */
@Service
public class StorageCleanupService {

    private final ModuleJDBCService modules;
    private final PluginProxy plugins;
    private final AutoUpdateService updates;
    private final ArtifactCleanupService cleanup = new ArtifactCleanupService();

    @Autowired
    public StorageCleanupService(DataSource dataSource, PluginProxy plugins, AutoUpdateService updates) {
        this(new ModuleJDBCService(dataSource), plugins, updates);
    }

    StorageCleanupService(ModuleJDBCService modules, PluginProxy plugins, AutoUpdateService updates) {
        this.modules = modules;
        this.plugins = plugins;
        this.updates = updates;
    }

    public record Inventory(int count, long bytes, long totalBytes, int unknownCount, long unknownBytes) {
        public Inventory(int count, long bytes, long totalBytes) {
            this(count, bytes, totalBytes, 0, 0);
        }
    }

    public record LibraryFile(String path, long bytes) {}

    public CompletableFuture<List<LibraryFile>> files(boolean obsolete) {
        var session = UserSession.getCurrent();
        if (session == null || !session.isAdminSession()) {
            return CompletableFuture.failedFuture(new SecurityException("Storage access denied"));
        }
        return updates.submit("Scanning library files…", () -> {
            var scan = scan();
            return obsolete ? scan.candidates().stream()
                    .map(candidate -> new LibraryFile(WorkingDir.getLibPath().relativize(candidate.path()).toString(), candidate.bytes()))
                    .toList() : scan.unknownFiles();
        });
    }

    public CompletableFuture<Long> cleanUnknown(Inventory approvedInventory) {
        var session = UserSession.getCurrent();
        if (session == null || !session.isAdminSession()
                || !session.hasPermission(SystemPermissions.SYSTEM_AUTO_UPDATE)) {
            return CompletableFuture.failedFuture(new SecurityException("Storage cleanup is not permitted"));
        }
        return updates.submit("Cleaning unrecognized library files…", () -> {
            try {
                var approved = scan();
                if (!summarize(approved).equals(approvedInventory)) {
                    throw new IllegalStateException("Library inventory changed; refresh before cleaning");
                }
                return cleanup.cleanUnknown(WorkingDir.getLibPath(), protectedArtifacts(), approved.unknownFiles());
            } catch (IOException failure) {
                throw new UncheckedIOException(failure);
            }
        });
    }

    /** Computes the reclaimable space on the shared download executor. */
    public CompletableFuture<Inventory> inspect() {
        return updates.submit("Scanning obsolete artifacts…", () -> summarize(scan()));
    }

    /** Removes obsolete archives only after an authorized explicit request. */
    public CompletableFuture<Long> clean(Inventory approvedInventory) {
        UserSession session = UserSession.getCurrent();
        if (session == null || !session.hasPermission(SystemPermissions.SYSTEM_AUTO_UPDATE)) {
            return CompletableFuture.failedFuture(new SecurityException("Storage cleanup is not permitted"));
        }
        return updates.submit("Cleaning obsolete artifacts…", () -> {
            try {
                var approved = scan();
                if (!summarize(approved).equals(approvedInventory)) {
                    throw new IllegalStateException("Library inventory changed; refresh before cleaning");
                }
                return cleanup.clean(WorkingDir.getLibPath(), protectedArtifacts(), approved.candidates());
            } catch (IOException failure) {
                throw new UncheckedIOException(failure);
            }
        });
    }

    private ArtifactCleanupService.Scan scan() {
        try {
            return cleanup.scan(WorkingDir.getLibPath(), protectedArtifacts());
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }

    private Set<AppArtifact> protectedArtifacts() {
        if (plugins.getRegistryProxy().isRestartRequired()
                || plugins.getPluginInstallService().isInstallationInProgress()) {
            throw new IllegalStateException("Cleanup unavailable during installation or pending restart");
        }
        var engine = modules.loadEngineModule();
        if (engine == null) {
            throw new IllegalStateException("Active engine is unknown");
        }
        var active = new HashSet<>(modules.loadActiveModules());
        active.add(engine);
        plugins.getPluginService().findNotRemovedPlugin().stream().map(PluginDTO::toArtifact).forEach(active::add);
        plugins.getPluginState().getPlugins().stream().map(PluginDTO::toArtifact).forEach(active::add);
        return active;
    }

    private Inventory summarize(ArtifactCleanupService.Scan scan) {
        return new Inventory(scan.candidates().size(),
                scan.candidates().stream().mapToLong(ArtifactCleanupService.Candidate::bytes).sum(),
                scan.totalBytes(), scan.unknownCount(), scan.unknownBytes());
    }
}
