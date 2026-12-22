package org.pacos.core.system.service;

import java.io.File;
import java.io.IOException;
import java.nio.file.FileStore;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import org.pacos.base.component.filepicker.RootDirsLoader;
import org.pacos.base.session.UserSession;
import org.pacos.config.property.WorkingDir;
import org.springframework.stereotype.Service;

@Service
public class StorageInfoService {
    public record Volume(String name, String type, long total, long available, List<String> paths) {}

    public CompletableFuture<List<Volume>> inspect() {
        var session = UserSession.getCurrent();
        if (session == null || !session.isAdminSession()) {
            return CompletableFuture.failedFuture(new SecurityException("Storage access denied"));
        }
        var roots = new LinkedHashSet<Path>();
        roots.add(WorkingDir.load().toAbsolutePath().normalize());
        for (File root : File.listRoots()) {
            roots.add(root.toPath());
        }
        RootDirsLoader.getConfiguredRoots().stream()
                .filter(root -> root.isPermittedFor(session.getRoles(), session.isAdminSession()))
                .map(root -> root.normalizedPath()).forEach(roots::add);
        return CompletableFuture.supplyAsync(() -> inspectRoots(List.copyOf(roots)),
                Thread::startVirtualThread).orTimeout(10, TimeUnit.SECONDS);
    }

    List<Volume> inspectRoots(List<Path> roots) {
        var volumes = new LinkedHashMap<FileStore, Volume>();
        var unavailable = new ArrayList<Volume>();
        for (Path root : roots) {
            try {
                var store = Files.getFileStore(root);
                var existing = volumes.get(store);
                var paths = new ArrayList<String>();
                if (existing != null) {
                    paths.addAll(existing.paths());
                }
                paths.add(root.toString());
                volumes.put(store, new Volume(store.name(), store.type(), store.getTotalSpace(),
                        store.getUsableSpace(), List.copyOf(paths)));
            } catch (IOException | SecurityException failure) {
                unavailable.add(new Volume("Unavailable", "", 0, 0, List.of(root.toString())));
            }
        }
        var result = new ArrayList<>(volumes.values());
        result.addAll(unavailable);
        return List.copyOf(result);
    }
}
