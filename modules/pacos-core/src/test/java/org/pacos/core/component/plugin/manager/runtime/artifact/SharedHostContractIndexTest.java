package org.pacos.core.component.plugin.manager.runtime.artifact;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.jar.Attributes;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import java.util.jar.Manifest;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SharedHostContractIndexTest {

    @TempDir
    Path directory;

    @Test
    void whenCallCreateThenIndexesOnlyExplicitHostArtifacts() throws IOException {
        Path contract = jar("contract", false, Map.of("a/Shared.class", ""));
        Path other = jar("other", false, Map.of("a/Private.class", ""));
        SharedHostContractIndex index = SharedHostContractIndex.create(
                List.of(new SharedHostContractIndex.Artifact("host:contract", contract)));
        assertTrue(index.isShared("a.Shared"));
        assertFalse(index.isShared("a.Private"));
        assertEquals(contract, index.classes().get("a.Shared").archive());
        assertTrue(Files.exists(other));
    }

    @Test
    void whenCallCreateThenCatalogIgnoresUnselectedHostArtifact() throws IOException {
        Map<String, Path> paths = new LinkedHashMap<>();
        for (String id : SharedContractArtifacts.IDS) {
            paths.put(id, jar(Integer.toString(paths.size()), false, Map.of()));
        }
        Path base = jar("base", false, Map.of("org/pacos/base/Contract.class", ""));
        paths.put("org.pacos:pacos-base", base);
        paths.put("host:other", jar("other", false, Map.of("host/Other.class", "")));
        SharedHostContractIndex index = SharedContractArtifacts.create(paths);
        assertTrue(index.isShared("org.pacos.base.Contract"));
        assertFalse(index.isShared("host.Other"));
        assertEquals(SharedContractArtifacts.IDS, index.artifacts().stream()
                .map(SharedHostContractIndex.Artifact::id).toList());
    }

    @Test
    void whenCallCreateThenExcludesPrivateRuntimeBridge() throws IOException {
        Path core = jar("core", false, Map.of(
                "org/pacos/runtime/spring/IsolatedSpringRuntime.class", "",
                "org/pacos/runtime/spring/IsolatedSpringRuntime$Inner.class", "",
                "org/pacos/core/PluginRuntime.class", ""));
        SharedHostContractIndex index = SharedHostContractIndex.create(
                List.of(new SharedHostContractIndex.Artifact("org.pacos:pacos-core", core)));
        assertFalse(index.isShared("org.pacos.runtime.spring.IsolatedSpringRuntime"));
        assertFalse(index.isShared("org.pacos.runtime.spring.IsolatedSpringRuntime$Inner"));
        assertTrue(index.isShared("org.pacos.core.PluginRuntime"));
    }

    @Test
    void whenCallCreateThenUsesMultiReleaseClassEntry() throws IOException {
        Map<String, String> entries = new LinkedHashMap<>();
        entries.put("a/Shared.class", "");
        entries.put("META-INF/versions/21/a/Shared.class", "");
        Path contract = jar("multi", true, entries);
        SharedHostContractIndex index = SharedHostContractIndex.create(
                List.of(new SharedHostContractIndex.Artifact("host:contract", contract)));
        assertEquals("META-INF/versions/21/a/Shared.class",
                index.classes().get("a.Shared").effectiveEntry());
    }

    @Test
    void whenCallCreateThenReportsMissingAndAmbiguousSources() throws IOException {
        IllegalArgumentException missing = assertThrows(IllegalArgumentException.class,
                () -> SharedContractArtifacts.create(Map.of()));
        assertTrue(missing.getMessage().contains("org.pacos:pacos-base"));
        Path first = jar("first", false, Map.of("a/Shared.class", ""));
        Path second = jar("second", false, Map.of("a/Shared.class", ""));
        IllegalArgumentException ambiguous = assertThrows(IllegalArgumentException.class,
                () -> SharedHostContractIndex.create(List.of(
                        new SharedHostContractIndex.Artifact("host:first", first),
                        new SharedHostContractIndex.Artifact("host:second", second))));
        assertTrue(ambiguous.getMessage().contains("host:first"));
        assertTrue(ambiguous.getMessage().contains("host:second"));
        IOException unavailable = assertThrows(IOException.class,
                () -> SharedHostContractIndex.create(List.of(
                        new SharedHostContractIndex.Artifact("host:missing", directory.resolve("missing.jar")))));
        assertTrue(unavailable.getMessage().contains("host:missing"));
    }

    @Test
    void whenCallCreateThenIsDeterministicAndImmutable() throws IOException {
        Path contract = jar("stable", false, Map.of("a/Shared.class", ""));
        List<SharedHostContractIndex.Artifact> artifacts =
                List.of(new SharedHostContractIndex.Artifact("host:contract", contract));
        SharedHostContractIndex first = SharedHostContractIndex.create(artifacts);
        SharedHostContractIndex second = SharedHostContractIndex.create(artifacts);
        assertEquals(first.classes(), second.classes());
        assertEquals(first.artifacts(), second.artifacts());
        assertThrows(UnsupportedOperationException.class, () -> first.classes().clear());
        assertThrows(UnsupportedOperationException.class, () -> first.artifacts().clear());
    }

    private Path jar(String name, boolean multiRelease, Map<String, String> entries) throws IOException {
        Path path = directory.resolve(name + ".jar");
        Manifest manifest = new Manifest();
        manifest.getMainAttributes().put(Attributes.Name.MANIFEST_VERSION, "1.0");
        manifest.getMainAttributes().putValue("Multi-Release", Boolean.toString(multiRelease));
        try (JarOutputStream output = new JarOutputStream(Files.newOutputStream(path), manifest)) {
            for (Map.Entry<String, String> entry : entries.entrySet()) {
                output.putNextEntry(new JarEntry(entry.getKey()));
                output.write(entry.getValue().getBytes());
                output.closeEntry();
            }
        }
        return path;
    }
}
