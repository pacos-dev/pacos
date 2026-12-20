package org.pacos.core.component.plugin.manager.runtime;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;
import org.pacos.core.component.plugin.dto.PluginDTO;
import org.pacos.core.component.plugin.manager.data.PluginJar;

import static org.junit.jupiter.api.Assertions.assertEquals;

@Isolated("Changes runtime selection and working directory properties")
class PluginRuntimeFormatTest {

    @TempDir
    Path directory;

    private String previousWorkingDir;
    private String previousSelection;

    @AfterEach
    void restoreProperties() {
        restore("workingDir", previousWorkingDir);
        restore("pacos.plugin.isolated-runtimes", previousSelection);
    }

    @Test
    void whenCallDetectThenSelectsLegacyV1AndV2FromActualArchiveEntries() throws Exception {
        configure();
        PluginJar legacy = archive("legacy", null);
        PluginJar v1 = archive("v1", "META-INF/pacos/lib/private.jar");
        PluginJar v2 = archive("v2", PluginClasspathDescriptor.ENTRY);
        assertEquals(PluginRuntimeFormat.LEGACY, PluginRuntimeFormat.detect(legacy, "legacy"));
        assertEquals(PluginRuntimeFormat.ISOLATED_V1, PluginRuntimeFormat.detect(v1, "v1"));
        assertEquals(PluginRuntimeFormat.ISOLATED_V2, PluginRuntimeFormat.detect(v2, "v2"));
    }

    @Test
    void whenCallDetectThenV2WithoutLibrariesTakesPriorityOverForcedV1() throws Exception {
        configure();
        System.setProperty("pacos.plugin.isolated-runtimes", "v2, legacy");
        PluginJar v2 = archive("v2", PluginClasspathDescriptor.ENTRY);
        PluginJar legacy = archive("legacy", null);
        assertEquals(PluginRuntimeFormat.ISOLATED_V2, PluginRuntimeFormat.detect(v2, "v2"));
        assertEquals(PluginRuntimeFormat.ISOLATED_V1, PluginRuntimeFormat.detect(legacy, "legacy"));
    }

    @Test
    void whenCallDetectThenMalformedDescriptorStillSelectsV2() throws Exception {
        configure();
        PluginJar invalid = archive("invalid", PluginClasspathDescriptor.ENTRY);
        assertEquals(PluginRuntimeFormat.ISOLATED_V2, PluginRuntimeFormat.detect(invalid, "invalid"));
    }

    private void configure() {
        previousWorkingDir = System.getProperty("workingDir");
        previousSelection = System.getProperty("pacos.plugin.isolated-runtimes");
        System.setProperty("workingDir", directory.toString());
        System.clearProperty("pacos.plugin.isolated-runtimes");
    }

    private PluginJar archive(String name, String entry) throws IOException {
        PluginDTO plugin = new PluginDTO();
        plugin.setGroupId("org.pacos.plugin");
        plugin.setArtifactName(name);
        plugin.setVersion("1.0.0");
        PluginJar archive = new PluginJar(plugin);
        Files.createDirectories(archive.getLibPath().getParent());
        try (JarOutputStream output = new JarOutputStream(Files.newOutputStream(archive.getLibPath()))) {
            if (entry != null) {
                output.putNextEntry(new JarEntry(entry));
                output.write("invalid".getBytes(StandardCharsets.UTF_8));
                output.closeEntry();
            }
        }
        return archive;
    }

    private static void restore(String property, String value) {
        if (value == null) {
            System.clearProperty(property);
        } else {
            System.setProperty(property, value);
        }
    }
}
