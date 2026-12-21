package org.pacos.core.component.plugin.manager.runtime;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.jar.JarOutputStream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PluginArtifactStructuralValidatorTest {

    @TempDir
    Path directory;

    @Test
    void whenCallPrepareThenPreservesDescriptorOrderAndCleansUp() throws Exception {
        byte[] first = jarBytes("first", Map.of("a/First.class", new byte[]{1}));
        byte[] second = jarBytes("second", Map.of("a/Second.class", new byte[]{2}));
        String json = descriptor(List.of(library("g:first:1", "first.jar", first),
                library("g:second:1", "second.jar", second)));
        Path outer = outer(json, Map.of(
                "META-INF/pacos/lib/first.jar", first,
                "META-INF/pacos/lib/second.jar", second));
        List<Path> extracted;
        try (var prepared = PluginArtifactStructuralValidator.prepare(outer, directory)) {
            assertEquals(2, prepared.descriptor().formatVersion());
            assertEquals(List.of("g:first:1", "g:second:1"),
                    prepared.descriptor().libraries().stream().map(PluginClasspathDescriptor.Library::gav).toList());
            extracted = prepared.privateLibraries();
            assertEquals(List.of("first.jar", "second.jar"),
                    extracted.stream().map(path -> path.getFileName().toString()).toList());
            List<PluginClasspathDescriptor.Library> declared = prepared.descriptor().libraries();
            assertThrows(UnsupportedOperationException.class, extracted::clear);
            assertThrows(UnsupportedOperationException.class, declared::clear);
        }
        assertTrue(extracted.stream().noneMatch(Files::exists));
    }

    @Test
    void whenCallPrepareWithClassifiedLibrariesThenPreserveBothArchives() throws Exception {
        byte[] linux = jarBytes("linux", Map.of("META-INF/native/linux.so", new byte[]{1}));
        byte[] mac = jarBytes("mac", Map.of("META-INF/native/mac.dylib", new byte[]{2}));
        Path outer = outer(descriptor(List.of(library("g:native:1:linux-x86_64", "native-1-linux-x86_64.jar", linux),
                library("g:native:1:osx-aarch_64", "native-1-osx-aarch_64.jar", mac))), Map.of(
                "META-INF/pacos/lib/native-1-linux-x86_64.jar", linux,
                "META-INF/pacos/lib/native-1-osx-aarch_64.jar", mac));
        try (var prepared = PluginArtifactStructuralValidator.prepare(outer, directory)) {
            assertEquals(2, prepared.privateLibraries().size());
        }
    }

    @Test
    void whenCallPrepareThenAcceptsPluginWithoutLibraries() throws Exception {
        Path outer = outer(descriptor(List.of()), Map.of("a/Plugin.class", new byte[]{1}));
        try (var prepared = PluginArtifactStructuralValidator.prepare(outer, directory)) {
            assertTrue(prepared.privateLibraries().isEmpty());
        }
    }

    @Test
    void whenCallPrepareThenRejectsMissingDescriptor() throws Exception {
        Path outer = jar("outer", Map.of("a/Plugin.class", new byte[]{1}));
        assertThrows(IOException.class, () -> PluginArtifactStructuralValidator.prepare(outer, directory));
    }

    @Test
    void whenCallPrepareThenRejectsUnsupportedVersion() throws Exception {
        Path outer = outer(descriptor(List.of()).replace("\"formatVersion\":2", "\"formatVersion\":3"), Map.of());
        assertThrows(IOException.class, () -> PluginArtifactStructuralValidator.prepare(outer, directory));
    }

    @Test
    void whenCallPrepareThenRejectsMalformedJsonDuplicateKeysAndMissingFields() throws Exception {
        for (String json : List.of("{", "{\"formatVersion\":2,\"formatVersion\":2,\"libraries\":[],\"sharedContracts\":[]}",
                "{\"formatVersion\":2}")) {
            Path outer = outer(json, Map.of());
            assertThrows(IOException.class, () -> PluginArtifactStructuralValidator.prepare(outer, directory));
        }
    }

    @Test
    void whenCallPrepareThenRejectsNonUtf8Descriptor() throws Exception {
        Path outer = jar("outer", Map.of(PluginClasspathDescriptor.ENTRY,
                descriptor(List.of()).getBytes(StandardCharsets.UTF_16)));
        assertThrows(IOException.class, () -> PluginArtifactStructuralValidator.prepare(outer, directory));
    }

    @Test
    void whenCallPrepareThenRejectsMissingAndUndeclaredLibraries() throws Exception {
        byte[] library = jarBytes("library", Map.of("a/One.class", new byte[]{1}));
        String json = descriptor(List.of(library("g:a:1", "a.jar", library)));
        Path missing = outer(json, Map.of());
        assertThrows(IOException.class, () -> PluginArtifactStructuralValidator.prepare(missing, directory));
        Path extra = outer(descriptor(List.of()), Map.of("META-INF/pacos/lib/a.jar", library));
        assertThrows(IOException.class, () -> PluginArtifactStructuralValidator.prepare(extra, directory));
    }

    @Test
    void whenCallPrepareThenRejectsDuplicatePathsAndCoordinates() throws Exception {
        byte[] library = jarBytes("library", Map.of("a/One.class", new byte[]{1}));
        String entry = library("g:a:1", "a.jar", library);
        Path duplicatePath = outer(descriptor(List.of(entry, library("g:b:1", "a.jar", library))),
                Map.of("META-INF/pacos/lib/a.jar", library));
        assertThrows(IOException.class, () -> PluginArtifactStructuralValidator.prepare(duplicatePath, directory));
        Path duplicateGav = outer(descriptor(List.of(entry, library("g:a:1", "b.jar", library))),
                Map.of("META-INF/pacos/lib/a.jar", library, "META-INF/pacos/lib/b.jar", library));
        assertThrows(IOException.class, () -> PluginArtifactStructuralValidator.prepare(duplicateGav, directory));
    }

    @Test
    void whenCallPrepareThenRejectsHashMismatchAndCleansExtractedFiles() throws Exception {
        byte[] library = jarBytes("library", Map.of("a/One.class", new byte[]{1}));
        String json = descriptor(List.of(library("g:a:1", "a.jar", library)))
                .replace(sha(library), "0".repeat(64));
        Path outer = outer(json, Map.of("META-INF/pacos/lib/a.jar", library));
        assertThrows(IOException.class, () -> PluginArtifactStructuralValidator.prepare(outer, directory));
        assertFalse(hasExtractionDirectory());
    }

    @Test
    void whenCallPrepareThenRejectsTraversalAndAmbiguousPaths() throws Exception {
        byte[] library = jarBytes("library", Map.of("a/One.class", new byte[]{1}));
        for (String name : List.of("../a.jar", "sub/a.jar", "a\\b.jar", "./a.jar")) {
            Path outer = outer(descriptor(List.of(library("g:a:1", name, library))), Map.of());
            assertThrows(IOException.class, () -> PluginArtifactStructuralValidator.prepare(outer, directory));
        }
        Path unsafeOuter = outer(descriptor(List.of()), Map.of("../escape.txt", new byte[]{1}));
        assertThrows(IOException.class, () -> PluginArtifactStructuralValidator.prepare(unsafeOuter, directory));
    }

    @Test
    void whenCallPrepareThenEnforcesDescriptorAndLibraryCountLimits() throws Exception {
        Path oversized = outer(descriptor(List.of()) + " ".repeat(65_536), Map.of());
        assertThrows(IOException.class, () -> PluginArtifactStructuralValidator.prepare(oversized, directory));
        List<String> libraries = new ArrayList<>();
        byte[] bytes = jarBytes("small", Map.of("a/One.class", new byte[]{1}));
        for (int i = 0; i < 257; i++) {
            libraries.add(library("g:a" + i + ":1", "a" + i + ".jar", bytes));
        }
        Path tooMany = outer(descriptor(libraries), Map.of());
        assertThrows(IOException.class, () -> PluginArtifactStructuralValidator.prepare(tooMany, directory));
    }

    @Test
    void whenCallPrepareThenRejectsExcessiveUncompressedLibraryData() throws Exception {
        Path bomb = directory.resolve("bomb.jar");
        try (JarOutputStream output = new JarOutputStream(Files.newOutputStream(bomb))) {
            output.putNextEntry(new JarEntry("large/data.bin"));
            byte[] block = new byte[1024 * 1024];
            for (int i = 0; i < 513; i++) {
                output.write(block);
            }
            output.closeEntry();
        }
        byte[] bytes = Files.readAllBytes(bomb);
        Path outer = outer(descriptor(List.of(library("g:bomb:1", "bomb.jar", bytes))),
                Map.of("META-INF/pacos/lib/bomb.jar", bytes));
        assertThrows(IOException.class, () -> PluginArtifactStructuralValidator.prepare(outer, directory));
        assertFalse(hasExtractionDirectory());
    }

    @Test
    void whenCallPrepareThenRejectsDamagedArchiveAndCleansUp() throws Exception {
        byte[] damaged = "not a jar".getBytes();
        Path outer = outer(descriptor(List.of(library("g:a:1", "a.jar", damaged))),
                Map.of("META-INF/pacos/lib/a.jar", damaged));
        assertThrows(IOException.class, () -> PluginArtifactStructuralValidator.prepare(outer, directory));
        assertFalse(hasExtractionDirectory());
    }

    @Test
    void whenCallPrepareThenRejectsEmptyPrivateLibrary() throws Exception {
        byte[] empty = jarBytes("empty", Map.of());
        Path outer = outer(descriptor(List.of(library("g:empty:1", "empty.jar", empty))),
                Map.of("META-INF/pacos/lib/empty.jar", empty));
        assertThrows(IOException.class, () -> PluginArtifactStructuralValidator.prepare(outer, directory));
        assertFalse(hasExtractionDirectory());
    }

    @Test
    void whenCallPrepareThenAcceptsSignedLibraryAndRejectsTamperedEntry() throws Exception {
        Path unsigned = jar("unsigned", Map.of("a/data.txt", "original".getBytes()));
        Path keyStore = directory.resolve("test-keystore.p12");
        run("keytool", "-genkeypair", "-alias", "test", "-keyalg", "RSA", "-keysize", "2048",
                "-validity", "1", "-dname", "CN=Test", "-storetype", "PKCS12",
                "-keystore", keyStore.toString(), "-storepass", "changeit", "-keypass", "changeit",
                "-noprompt");
        Path signed = directory.resolve("signed.jar");
        run("jarsigner", "-keystore", keyStore.toString(), "-storepass", "changeit",
                "-signedjar", signed.toString(), unsigned.toString(), "test");
        byte[] valid = Files.readAllBytes(signed);
        Path outer = outer(descriptor(List.of(library("g:signed:1", "signed.jar", valid))),
                Map.of("META-INF/pacos/lib/signed.jar", valid));
        try (var prepared = PluginArtifactStructuralValidator.prepare(outer, directory)) {
            assertEquals(1, prepared.privateLibraries().size());
        }
        Map<String, byte[]> entries = new LinkedHashMap<>();
        try (JarFile jar = new JarFile(signed.toFile())) {
            for (var entry : jar.stream().toList()) {
                if (!entry.isDirectory()) {
                    entries.put(entry.getName(), entry.getName().equals("a/data.txt")
                            ? "modified".getBytes() : jar.getInputStream(entry).readAllBytes());
                }
            }
        }
        byte[] tampered = jarBytes("tampered", entries);
        Path changed = outer(descriptor(List.of(library("g:signed:1", "signed.jar", tampered))),
                Map.of("META-INF/pacos/lib/signed.jar", tampered));
        assertThrows(IOException.class, () -> PluginArtifactStructuralValidator.prepare(changed, directory));
        assertFalse(hasExtractionDirectory());
    }

    private boolean hasExtractionDirectory() throws IOException {
        try (var files = Files.list(directory)) {
            return files.anyMatch(path -> path.getFileName().toString().startsWith("pacos-plugin-libs-"));
        }
    }

    private static String descriptor(List<String> libraries) {
        return "{\"formatVersion\":2,\"libraries\":[" + String.join(",", libraries)
                + "]}";
    }

    private static String library(String gav, String name, byte[] bytes) throws Exception {
        return "{\"gav\":\"" + gav + "\",\"path\":\"META-INF/pacos/lib/" + name
                + "\",\"sha256\":\"" + sha(bytes) + "\"}";
    }

    private static String sha(byte[] bytes) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
    }

    private Path outer(String json, Map<String, byte[]> entries) throws IOException {
        Map<String, byte[]> all = new LinkedHashMap<>(entries);
        all.put(PluginClasspathDescriptor.ENTRY, json.getBytes());
        return jar("outer", all);
    }

    private byte[] jarBytes(String name, Map<String, byte[]> entries) throws IOException {
        Path path = jar(name, entries);
        return Files.readAllBytes(path);
    }

    private Path jar(String name, Map<String, byte[]> entries) throws IOException {
        Path path = directory.resolve(name + ".jar");
        try (JarOutputStream output = new JarOutputStream(Files.newOutputStream(path))) {
            for (var entry : entries.entrySet()) {
                output.putNextEntry(new JarEntry(entry.getKey()));
                output.write(entry.getValue());
                output.closeEntry();
            }
        }
        return path;
    }

    private static void run(String... command) throws Exception {
        Process process = new ProcessBuilder(command).redirectErrorStream(true).start();
        String output = new String(process.getInputStream().readAllBytes());
        assertEquals(0, process.waitFor(), output);
    }
}
