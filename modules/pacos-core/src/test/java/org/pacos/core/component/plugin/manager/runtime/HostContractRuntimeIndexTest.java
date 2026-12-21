package org.pacos.core.component.plugin.manager.runtime;

import java.io.IOException;
import java.net.URI;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.jar.Attributes;
import java.util.jar.JarFile;
import java.util.jar.JarOutputStream;
import java.util.jar.Manifest;
import java.util.zip.CRC32;
import java.util.zip.ZipEntry;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.io.TempDir;
import org.pacos.core.component.plugin.manager.runtime.artifact.SharedContractArtifacts;
import org.pacos.core.component.plugin.manager.runtime.artifact.SharedHostContractIndex;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HostContractRuntimeIndexTest {

    @TempDir
    Path directory;

    @Test
    void whenCallCreateThenIndexesOnlyArchivesVisibleToRuntimeLoader() throws Exception {
        try (URLClassLoader loader = loader()) {
            HostContractRuntimeIndex host = HostContractRuntimeIndex.create(loader);
            assertEquals(SharedContractArtifacts.IDS.size(), host.index().artifacts().size());
            assertTrue(host.index().artifacts().stream().allMatch(artifact -> artifact.path().startsWith(directory)));
        }
    }

    @Test
    @EnabledIfSystemProperty(named = "pacos.test.engineJar", matches = ".+")
    void whenUsePackagedEngineThenIndexSharedContractsWithoutMavenMetadata() throws Exception {
        Path engine = Path.of(System.getProperty("pacos.test.engineJar"));
        Path root = engine.getParent().getParent().getParent();
        org.springframework.boot.loader.net.protocol.Handlers.register();
        List<URL> urls = new ArrayList<>();
        for (String module : List.of("pacos-base", "pacos-common", "pacos-core", "pacos-theme")) {
            urls.add(root.resolve("modules").resolve(module).resolve("target/classes").toUri().toURL());
        }
        urls.add(root.resolve("pacos-config/target/classes").toUri().toURL());
        try (JarFile jar = new JarFile(engine.toFile())) {
            var runtimeVaadin = jar.stream().map(ZipEntry::getName)
                    .filter(name -> name.matches("BOOT-INF/lib/(vaadin|flow)-.+-[0-9][A-Za-z0-9._+-]*\\.jar"))
                    .map(name -> name.substring("BOOT-INF/lib/".length()))
                    .map(name -> name.replaceFirst("-[0-9].*\\.jar$", ""))
                    .filter(name -> !List.of("vaadin-dev-server", "flow-build-tools", "flow-devloop-daemon").contains(name))
                    .map(name -> "com.vaadin:" + name).toList();
            assertTrue(SharedContractArtifacts.IDS.containsAll(runtimeVaadin),
                    () -> "Missing Vaadin runtime artifacts: " + runtimeVaadin.stream()
                            .filter(id -> !SharedContractArtifacts.IDS.contains(id)).toList());

            for (String entry : jar.stream().map(ZipEntry::getName)
                    .filter(name -> name.startsWith("BOOT-INF/lib/") && name.endsWith(".jar")).toList()) {
                urls.add(URI.create("jar:nested:" + engine.toAbsolutePath() + "/!" + entry + "!/").toURL());
            }
        }
        try (var loader = new org.springframework.boot.loader.launch.LaunchedClassLoader(false,
                urls.toArray(URL[]::new), null)) {
            HostContractRuntimeIndex host = HostContractRuntimeIndex.create(loader);
            List<Path> copies;
            try {
                assertEquals(SharedContractArtifacts.IDS.size(), host.index().artifacts().size());
                copies = host.index().artifacts().stream().map(SharedHostContractIndex.Artifact::path)
                        .filter(Files::isRegularFile).toList();
                assertTrue(!copies.isEmpty(), "Expected copies of nested host contracts");
                for (Path copy : copies) {
                    Path parent = copy.getParent();
                    if (Files.getFileStore(parent).supportsFileAttributeView("posix")) {
                        assertEquals(PosixFilePermissions.fromString("rwx------"), Files.getPosixFilePermissions(parent));
                    }
                }
            } finally {
                host.close();
            }
            assertTrue(copies.stream().noneMatch(Files::exists));
            assertTrue(copies.stream().map(Path::getParent).noneMatch(Files::exists));
        }
    }

    @Test
    void whenCallCreateThenReportsMissingContractFromCoreOnlyMavenRuntime() {
        IOException failure = assertThrows(IOException.class,
                () -> HostContractRuntimeIndex.create(getClass().getClassLoader()));
        assertTrue(failure.getMessage().contains("jakarta.servlet:jakarta.servlet-api"));
    }

    @Test
    @EnabledIfSystemProperty(named = "pacos.test.ideServletJar", matches = ".+")
    void whenRunWithDevelopmentClassDirectoriesAndServletDependencyThenResolveHost() throws Exception {
        URL servlet = Path.of(System.getProperty("pacos.test.ideServletJar")).toUri().toURL();
        try (URLClassLoader loader = new URLClassLoader(new URL[]{servlet}, getClass().getClassLoader())) {
            HostContractRuntimeIndex host = HostContractRuntimeIndex.create(loader);
            assertEquals(SharedContractArtifacts.IDS.size(), host.index().artifacts().size());
            assertTrue(host.index().artifacts().stream().anyMatch(artifact ->
                    artifact.path().endsWith(Path.of("target", "classes"))));
        }
    }

    @Test
    void whenCallCreateThenReportsMissingRequiredArchive() throws Exception {
        try (URLClassLoader loader = loader(1)) {
            IOException failure = assertThrows(IOException.class, () -> HostContractRuntimeIndex.create(loader));
            assertTrue(failure.getMessage().contains("Expected one host shared contract"));
        }
    }

    @Test
    void whenCallCreateWithDevelopmentVariableFieldClassesThenDoesNotNeedMavenMetadata() throws Exception {
        String id = "org.vaadin.addons.variable:variable-field";
        String witness = "org/vaadin/addons/variablefield/provider/VariableProvider.class";
        Path classes = Files.createDirectories(directory.resolve("variable-field/target/classes"));
        Path classFile = classes.resolve(witness);
        Files.createDirectories(classFile.getParent());
        try (var input = getClass().getClassLoader().getResourceAsStream(witness)) {
            Files.copy(java.util.Objects.requireNonNull(input), classFile);
        }
        try (URLClassLoader loader = loader(0, classes.toUri().toURL(), id)) {
            HostContractRuntimeIndex host = HostContractRuntimeIndex.create(loader);
            assertTrue(host.index().artifacts().stream().anyMatch(artifact -> artifact.path().equals(classes)));
        }
    }

    @Test
    void whenNestedArchiveHasMatchingGroupThenIndexItsCopyAndDeleteItOnClose() throws Exception {
        Path nested = directory.resolve("pacos-core-3.8.0.jar");
        String witness = "org/pacos/core/component/plugin/manager/PluginLifecycle.class";
        try (URLClassLoader fixtures = loader()) {
            writeArchive(nested, witness);
            byte[] contents = Files.readAllBytes(nested);
            Path outer = directory.resolve("engine.jar");
            String entryName = "BOOT-INF/lib/" + nested.getFileName();
            CRC32 crc = new CRC32();
            crc.update(contents);
            try (var jar = new JarOutputStream(Files.newOutputStream(outer))) {
                ZipEntry entry = new ZipEntry(entryName);
                entry.setMethod(ZipEntry.STORED);
                entry.setSize(contents.length);
                entry.setCrc(crc.getValue());
                jar.putNextEntry(entry);
                jar.write(contents);
            }

            Path competing = directory.resolve("pacos-core-9.0.jar");
            writeArchive(competing, "example/other/Marker.class");
            List<URL> urls = new ArrayList<>(Arrays.asList(fixtures.getURLs()));
            urls.remove(nested.toUri().toURL());
            urls.add(competing.toUri().toURL());
            org.springframework.boot.loader.net.protocol.Handlers.register();
            urls.add(URI.create("jar:nested:" + outer.toUri().getRawPath() + "/!" + entryName + "!/").toURL());

            try (var loader = new org.springframework.boot.loader.launch.LaunchedClassLoader(
                    false, urls.toArray(URL[]::new), null)) {
                HostContractRuntimeIndex host = HostContractRuntimeIndex.create(loader);
                Path copy;
                try {
                    assertEquals(SharedContractArtifacts.IDS.size(), host.index().artifacts().size());
                    copy = host.index().artifacts().stream().map(SharedHostContractIndex.Artifact::path)
                            .filter(path -> path.getFileName().toString().equals("contract.jar"))
                            .findFirst().orElseThrow();
                    assertEquals(-1, Files.mismatch(nested, copy));
                } finally {
                    host.close();
                }
                assertFalse(Files.exists(copy.getParent()));
            }
        }
    }

    @Test
    void whenWitnessAndSelectedArchiveDifferThenRejectTheIndex() throws Exception {
        Path witnessArchive = directory.resolve("unexpected.jar");
        writeArchive(witnessArchive, "org/pacos/core/component/plugin/manager/PluginLifecycle.class");
        try (URLClassLoader loader = loader(0, witnessArchive.toUri().toURL(), null)) {
            var failure = assertThrows(IOException.class, () -> HostContractRuntimeIndex.create(loader));
            assertTrue(failure.getMessage().contains("pacos-core witness source differs from archive"));
        }
    }

    private void writeArchive(Path archive, String classEntry) throws IOException {
        Manifest manifest = new Manifest();
        manifest.getMainAttributes().put(Attributes.Name.MANIFEST_VERSION, "1.0");
        try (var jar = new JarOutputStream(Files.newOutputStream(archive), manifest)) {
            jar.putNextEntry(new ZipEntry(classEntry));
        }
    }

    private URLClassLoader loader() throws IOException {
        return loader(0);
    }

    private URLClassLoader loader(int skip) throws IOException {
        return loader(skip, null, null);
    }

    private URLClassLoader loader(int skip, URL developmentClasses, String omittedId) throws IOException {
        List<URL> urls = new ArrayList<>();
        if (developmentClasses != null) urls.add(developmentClasses);
        for (String id : SharedContractArtifacts.IDS.subList(skip, SharedContractArtifacts.IDS.size())) {
            if (id.equals(omittedId)) continue;
            String artifact = id.substring(id.indexOf(':') + 1);
            Path archive = directory.resolve(artifact + "-3.8.0.jar");
            Manifest manifest = new Manifest();
            manifest.getMainAttributes().put(Attributes.Name.MANIFEST_VERSION, "1.0");
            try (JarOutputStream ignored = new JarOutputStream(Files.newOutputStream(archive), manifest)) {
                // Source discovery only needs the manifest in these fixture JARs.
            }
            urls.add(archive.toUri().toURL());
        }
        return new URLClassLoader(urls.toArray(URL[]::new), null);
    }
}
