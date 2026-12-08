package org.pacos.core.component.filepicker.service;

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.pacos.base.component.filepicker.FilePickerAccess;
import org.pacos.base.component.filepicker.FilePickerRoot;
import org.pacos.base.component.filepicker.RootDirsLoader;
import org.pacos.core.component.filepicker.FilePickerPolicy;
import org.pacos.core.component.registry.proxy.RegistryProxy;
import org.pacos.core.component.registry.service.RegistryName;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class FilePickerPolicyServiceTest {

    @AfterEach
    void clearRoots() {
        RootDirsLoader.configure(List.of());
    }

    @Test
    void constructorLoadsPersistedPolicy() {
        RegistryProxy registry = org.mockito.Mockito.mock(RegistryProxy.class);
        FilePickerRoot root = new FilePickerRoot("/tmp", FilePickerAccess.PERMIT_ALL);
        when(registry.readRegistry(RegistryName.FILE_PICKER_ROOTS, FilePickerPolicy.class))
                .thenReturn(Optional.of(new FilePickerPolicy(List.of(root))));

        new FilePickerPolicyService(registry);

        assertEquals(List.of(root), RootDirsLoader.getConfiguredRoots());
    }

    @Test
    void saveRemovesDuplicatesPersistsAndActivatesPolicy() {
        RegistryProxy registry = org.mockito.Mockito.mock(RegistryProxy.class);
        when(registry.readRegistry(RegistryName.FILE_PICKER_ROOTS, FilePickerPolicy.class))
                .thenReturn(Optional.empty());
        FilePickerPolicyService service = new FilePickerPolicyService(registry);
        FilePickerRoot root = new FilePickerRoot("/tmp", FilePickerAccess.PERMIT_ALL);

        service.save(List.of(root, root));

        verify(registry).saveRegistry(eq(RegistryName.FILE_PICKER_ROOTS),
                eq(new FilePickerPolicy(List.of(root))));
        assertEquals(List.of(root), RootDirsLoader.getConfiguredRoots());
        assertEquals(RootDirsLoader.isAllowed(Path.of("/tmp")), service.isAllowed(Path.of("/tmp")));
    }
}
