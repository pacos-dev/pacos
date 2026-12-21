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

class PluginArtifactIndexTest {

    @TempDir
    Path directory;

    @Test
    void whenCallCreateThenIndexesSingleJar() throws IOException {
        Path outer = jar("outer", null, Map.of("a/One.class", "", "a/readme.txt", "hello", "module-info.class", ""));
        PluginArtifactIndex index = PluginArtifactIndex.create(List.of(outer));
        assertEquals(outer, index.classes().get("a.One").source());
        assertEquals("a/One.class", index.classes().get("a.One").effectiveEntry());
        assertFalse(index.classes().containsKey("module-info"));
        assertEquals(outer, index.resources().get("a/readme.txt").getFirst().source());
    }

    @Test
    void whenCallCreateThenPreservesOrderedCollisionsAndResources() throws IOException {
        Path outer = jar("outer", null, Map.of("a/One.class", "", "same.txt", ""));
        Path first = jar("first", null, Map.of("a/One.class", "", "a/Two.class", "", "same.txt", ""));
        Path second = jar("second", null, Map.of("a/Two.class", "", "same.txt", ""));
        PluginArtifactIndex index = PluginArtifactIndex.create(List.of(outer, first, second));
        assertEquals(List.of(outer, first), index.collisions().get("a.One").stream().map(PluginArtifactIndex.ClassEntry::source).toList());
        assertEquals(List.of(first, second), index.collisions().get("a.Two").stream().map(PluginArtifactIndex.ClassEntry::source).toList());
        assertEquals(List.of(outer, first, second), index.resources().get("same.txt").stream().map(PluginArtifactIndex.ResourceEntry::source).toList());
        assertEquals(outer, index.classes().get("a.One").source());
    }

    @Test
    void whenCallCreateThenUsesEffectiveMultiReleaseView() throws IOException {
        Manifest manifest = manifest(true);
        Map<String, String> entries = new LinkedHashMap<>();
        entries.put("a/One.class", "");
        entries.put("META-INF/versions/17/a/One.class", "");
        entries.put("META-INF/versions/21/a/One.class", "");
        entries.put("META-INF/versions/22/a/One.class", "");
        entries.put("META-INF/versions/21/a/Two.class", "");
        Path outer = jar("multi", manifest, entries);
        PluginArtifactIndex index = PluginArtifactIndex.create(List.of(outer));
        assertEquals("META-INF/versions/21/a/One.class", index.classes().get("a.One").effectiveEntry());
        assertEquals("META-INF/versions/21/a/Two.class", index.classes().get("a.Two").effectiveEntry());
        assertEquals(2, index.classes().size());
    }

    @Test
    void whenCallCreateThenIgnoresVersionedClassesWithoutMultiReleaseFlag() throws IOException {
        Path outer = jar("plain", manifest(false), Map.of("a/One.class", "", "META-INF/versions/21/a/Two.class", ""));
        PluginArtifactIndex index = PluginArtifactIndex.create(List.of(outer));
        assertEquals(List.of("a.One"), List.copyOf(index.classes().keySet()));
    }

    @Test
    void whenCallCreateThenReadsServicesAndSealing() throws IOException {
        Manifest manifest = manifest(false);
        manifest.getMainAttributes().putValue("Sealed", "true");
        Attributes section = new Attributes();
        section.putValue("Sealed", "false");
        section.putValue("Implementation-Version", "2");
        manifest.getEntries().put("a/", section);
        Path outer = jar("service", manifest, Map.of("a/One.class", "",
                "META-INF/services/a.Service", "# comment\na.First # inline\na.First\n\na.Second\n"));
        PluginArtifactIndex index = PluginArtifactIndex.create(List.of(outer));
        assertEquals(List.of("a.First", "a.First", "a.Second"), index.services().get("a.Service").getFirst().providers());
        assertFalse(index.packages().get("a").getFirst().sealed());
        assertEquals("2", index.packages().get("a").getFirst().implementationVersion());
    }

    @Test
    void whenCallCreateThenPreservesDescriptorsAndPackageMetadataAcrossSources() throws IOException {
        Manifest sealed = manifest(false);
        sealed.getMainAttributes().putValue("Sealed", "true");
        Path outer = jar("outer", sealed, Map.of("a/One.class", "",
                "META-INF/services/a.Service", "a.First\n"));
        Path nested = jar("nested", null, Map.of("a/Two.class", "",
                "META-INF/services/a.Service", "a.First\na.Second\n"));
        PluginArtifactIndex index = PluginArtifactIndex.create(List.of(outer, nested));
        assertEquals(List.of(outer, nested), index.services().get("a.Service").stream()
                .map(PluginArtifactIndex.ServiceDescriptor::source).toList());
        assertEquals(List.of(true, false), index.packages().get("a").stream()
                .map(PluginArtifactIndex.PackageMetadata::sealed).toList());
        assertEquals(List.of("a.First", "a.Second"), index.services().get("a.Service").get(1).providers());
    }

    @Test
    void whenCallCreateThenRejectsDamagedArchive() throws IOException {
        Path broken = directory.resolve("broken.jar");
        Files.writeString(broken, "not a jar");
        List<Path> archives = List.of(broken);
        assertThrows(IOException.class, () -> PluginArtifactIndex.create(archives));
    }

    @Test
    void whenCallCreateThenIsDeterministicAndImmutable() throws IOException {
        Path outer = jar("stable", null, Map.of("a/One.class", "", "same.txt", ""));
        Path nested = jar("nested", null, Map.of("a/One.class", "", "same.txt", ""));
        PluginArtifactIndex first = PluginArtifactIndex.create(List.of(outer, nested));
        PluginArtifactIndex second = PluginArtifactIndex.create(List.of(outer, nested));
        assertEquals(first.classes(), second.classes());
        assertEquals(first.resources(), second.resources());
        assertEquals(first.collisions(), second.collisions());
        var classes = first.classes();
        var resources = first.resources().get("same.txt");
        var collisions = first.collisions().get("a.One");
        assertThrows(UnsupportedOperationException.class, classes::clear);
        assertThrows(UnsupportedOperationException.class, resources::clear);
        assertThrows(UnsupportedOperationException.class, collisions::clear);
    }

    @Test
    void whenCallCreateThenReleasesArchives() throws IOException {
        Path outer = jar("delete", null, Map.of("a/One.class", ""));
        PluginArtifactIndex.create(List.of(outer));
        Files.delete(outer);
        assertFalse(Files.exists(outer));
    }

    private Path jar(String name, Manifest manifest, Map<String, String> entries) throws IOException {
        Path path = directory.resolve(name + ".jar");
        try (JarOutputStream output = manifest == null
                ? new JarOutputStream(Files.newOutputStream(path))
                : new JarOutputStream(Files.newOutputStream(path), manifest)) {
            for (Map.Entry<String, String> entry : entries.entrySet()) {
                output.putNextEntry(new JarEntry(entry.getKey()));
                output.write(entry.getValue().getBytes());
                output.closeEntry();
            }
        }
        return path;
    }

    private Manifest manifest(boolean multiRelease) {
        Manifest manifest = new Manifest();
        manifest.getMainAttributes().put(Attributes.Name.MANIFEST_VERSION, "1.0");
        manifest.getMainAttributes().putValue("Multi-Release", Boolean.toString(multiRelease));
        return manifest;
    }
}
