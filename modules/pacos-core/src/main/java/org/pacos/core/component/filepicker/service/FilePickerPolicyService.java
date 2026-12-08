package org.pacos.core.component.filepicker.service;

import java.nio.file.Path;
import java.util.List;

import org.pacos.base.component.filepicker.FilePickerRoot;
import org.pacos.base.component.filepicker.RootDirsLoader;
import org.pacos.core.component.filepicker.FilePickerPolicy;
import org.pacos.core.component.registry.proxy.RegistryProxy;
import org.pacos.core.component.registry.service.RegistryName;
import org.springframework.stereotype.Service;

/** Bridges the role-backed registry configuration and the base file picker. */
@Service
public class FilePickerPolicyService {

    private final RegistryProxy registryProxy;

    public FilePickerPolicyService(RegistryProxy registryProxy) {
        this.registryProxy = registryProxy;
        registryProxy.readRegistry(RegistryName.FILE_PICKER_ROOTS, FilePickerPolicy.class)
                .map(FilePickerPolicy::roots)
                .ifPresent(RootDirsLoader::configure);
    }

    public List<FilePickerRoot> currentRoots() {
        return RootDirsLoader.getCurrentRoots();
    }

    public boolean isAllowed(Path path) {
        return RootDirsLoader.isAllowed(path);
    }

    public void save(List<FilePickerRoot> roots) {
        List<FilePickerRoot> normalized = roots == null ? List.of() : roots.stream().distinct().toList();
        registryProxy.saveRegistry(RegistryName.FILE_PICKER_ROOTS, new FilePickerPolicy(normalized));
        RootDirsLoader.configure(normalized);
    }
}
