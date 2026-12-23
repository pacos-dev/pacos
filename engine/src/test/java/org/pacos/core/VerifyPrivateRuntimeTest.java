package org.pacos.core;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

class VerifyPrivateRuntimeTest {
    @TempDir
    Path directory;

    @Test
    void acceptsArchiveWithoutPomProperties() throws IOException {
        Fixture fixture = fixture("version=1\ng:a:1\n", Map.of("BOOT-INF/lib/a-1.jar", library(null)));
        assertDoesNotThrow(() -> VerifyPrivateRuntime.verify(fixture.engine(), fixture.config()));
    }

    @Test
    void acceptsCatalogInConfigJarAndValidMetadata() throws IOException {
        Path config = directory.resolve("config.jar");
        writeJar(config, Map.of("META-INF/pacos/platform-isolated-versions-v1.txt",
                "version=1\ng:a:1\n".getBytes(),
                "META-INF/pacos/platform-isolated-artifacts-v1.txt", "version=1\ng:a\n".getBytes()));
        Path engine = directory.resolve("engine.jar");
        writeJar(engine, Map.of("BOOT-INF/lib/a-1.jar",
                library("groupId=g\nartifactId=a\nversion=1\n")));
        assertDoesNotThrow(() -> VerifyPrivateRuntime.verify(engine, config));
    }

    @Test
    void rejectsCatalogMissingFromConfigJar() throws IOException {
        Path config = directory.resolve("config.jar");
        writeJar(config, Map.of());
        Path engine = directory.resolve("engine.jar");
        writeJar(engine, Map.of());
        assertThrows(IOException.class, () -> VerifyPrivateRuntime.verify(engine, config));
    }

    @Test
    void rejectsMetadataMismatch() throws IOException {
        Fixture fixture = fixture("version=1\ng:a:1\n",
                Map.of("BOOT-INF/lib/a-1.jar", library("groupId=other\nartifactId=a\nversion=1\n")));
        assertThrows(IOException.class, () -> VerifyPrivateRuntime.verify(fixture.engine(), fixture.config()));
    }

    @Test
    void rejectsMissingAndAmbiguousArchives() throws IOException {
        Fixture missing = fixture("version=1\ng:a:1\n", Map.of());
        assertThrows(IOException.class, () -> VerifyPrivateRuntime.verify(missing.engine(), missing.config()));
        Fixture ambiguous = fixture("version=1\ng:a:1\n", Map.of(
                "BOOT-INF/lib/a-1.jar", library(null), "BOOT-INF/lib/a-2.jar", library(null)));
        assertThrows(IOException.class, () -> VerifyPrivateRuntime.verify(ambiguous.engine(), ambiguous.config()));
    }

    @Test
    void rejectsOneArchiveClaimedByTwoCoordinates() throws IOException {
        Path config = directory.resolve("config");
        Path root = config.resolve("META-INF/pacos");
        Files.createDirectories(root);
        Files.writeString(root.resolve("platform-isolated-artifacts-v1.txt"), "version=1\ng:a\nh:a-1\n");
        Files.writeString(root.resolve("platform-isolated-versions-v1.txt"), "version=1\ng:a:1-2\nh:a-1:2\n");
        Path engine = directory.resolve("engine.jar");
        writeJar(engine, Map.of("BOOT-INF/lib/a-1-2.jar", library(null)));
        assertThrows(IOException.class, () -> VerifyPrivateRuntime.verify(engine, config));
    }

    @Test
    void rejectsBadCatalog() throws IOException {
        for (String catalog : new String[] { "version=2\ng:a:1\n", "version=1\ng:a:1\ng:a:1\n",
                "version=1\n", "version=1\ng:a:linux:1\n" }) {
            Fixture fixture = fixture(catalog, Map.of());
            assertThrows(IOException.class, () -> VerifyPrivateRuntime.verify(fixture.engine(), fixture.config()));
        }
    }

    @Test
    void rejectsMissingCatalog() throws IOException {
        Path engine = directory.resolve("engine.jar");
        writeJar(engine, Map.of());
        Path missing = directory.resolve("missing");
        assertThrows(IOException.class, () -> VerifyPrivateRuntime.verify(engine, missing));
    }

    private Fixture fixture(String catalog, Map<String, byte[]> entries) throws IOException {
        Path config = directory.resolve("config");
        Path file = config.resolve("META-INF/pacos/platform-isolated-versions-v1.txt");
        Files.createDirectories(file.getParent());
        Files.writeString(file, catalog);
        Files.writeString(file.getParent().resolve("platform-isolated-artifacts-v1.txt"), "version=1\ng:a\n");
        Path engine = directory.resolve("engine.jar");
        writeJar(engine, entries);
        return new Fixture(engine, config);
    }

    private record Fixture(Path engine, Path config) {}

    private static byte[] library(String properties) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (JarOutputStream jar = new JarOutputStream(bytes)) {
            if (properties != null) {
                jar.putNextEntry(new JarEntry("META-INF/maven/g/a/pom.properties"));
                jar.write(properties.getBytes());
                jar.closeEntry();
            }
        }
        return bytes.toByteArray();
    }

    private static void writeJar(Path path, Map<String, byte[]> entries) throws IOException {
        try (JarOutputStream jar = new JarOutputStream(Files.newOutputStream(path))) {
            for (var entry : entries.entrySet()) {
                jar.putNextEntry(new JarEntry(entry.getKey()));
                jar.write(entry.getValue());
                jar.closeEntry();
            }
        }
    }
}
