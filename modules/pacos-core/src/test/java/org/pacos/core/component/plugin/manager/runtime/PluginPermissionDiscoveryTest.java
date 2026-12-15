package org.pacos.core.component.plugin.manager.runtime;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.pacos.base.exception.PacosException;
import org.pacos.base.security.Permission;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class PluginPermissionDiscoveryTest {

    @TempDir
    Path directory;

    @Test
    void whenScanOwnedThenIgnoreForeignAndUnrelatedClasses() throws Exception {
        var archive = directory.resolve("probe.jar");
        try (var output = new JarOutputStream(Files.newOutputStream(archive))) {
            for (String name : Set.of("org/pacos/plugin/probe/Foreign.class",
                    "org/pacos/plugin/probe/Ordinary.class", "org/pacos/plugin/other/Ignored.class",
                    "org/pacos/plugin/probe/resource.txt")) {
                output.putNextEntry(new JarEntry(name));
                output.closeEntry();
            }
        }
        var loader = mock(ClassLoader.class);
        doReturn(HostPermission.class).when(loader).loadClass("org.pacos.plugin.probe.Foreign");
        doReturn(String.class).when(loader).loadClass("org.pacos.plugin.probe.Ordinary");
        assertTrue(PluginPermissionDiscovery.scanOwned(archive, loader, "probe").isEmpty());
        verify(loader, never()).loadClass("org.pacos.plugin.other.Ignored");
    }

    @Test
    void whenScanMissingArchiveThenWrapIoFailure() {
        var archive = directory.resolve("missing.jar");
        var loader = getClass().getClassLoader();
        assertThrows(PacosException.class, () -> PluginPermissionDiscovery.scanOwned(archive, loader, "probe"));
    }

    @Test
    void whenScanWithoutLoaderThenReject() {
        assertThrows(PacosException.class, () -> PluginPermissionDiscovery.scan(null));
    }

    private enum HostPermission implements Permission {
        READ;

        public String getKey() { return "probe.read"; }
        public String getLabel() { return "Read"; }
        public String getCategory() { return "Probe"; }
        public String getDescription() { return "Read"; }
    }
}
