package org.pacos.core.component.plugin.manager.runtime;

import com.vaadin.flow.internal.ReflectionCache;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;
import org.pacos.core.component.plugin.dto.PluginDTO;
import org.pacos.core.component.plugin.manager.data.PluginJar;
import org.pacos.plugin.probe.PrivateDependency;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Isolated("Uses a temporary working directory and Vaadin cache clearing action")
class PluginPrivateLibrariesTest {

    private static final String PREFIX = "META-INF/pacos/lib/";

    @TempDir
    Path tempDir;

    private Path extractionRoot;
    private String previousWorkingDir;

    @BeforeEach
    void prepareDirectories() throws IOException {
        extractionRoot = Files.createDirectory(tempDir.resolve("extracted"));
        previousWorkingDir = System.getProperty("workingDir");
        System.setProperty("workingDir", tempDir.toString());
    }

    @AfterEach
    void restoreWorkingDirectory() {
        if (previousWorkingDir == null) {
            System.clearProperty("workingDir");
        } else {
            System.setProperty("workingDir", previousWorkingDir);
        }
    }

    @Test
    void whenInspectBundledArchiveThenDetectPrivateLibraries() throws Exception {
        var jar = new PluginJar(plugin());
        writeArchive(jar.getLibPath(), List.of(PREFIX + "private.jar"), nestedJar());
        assertTrue(jar.hasPrivateLibraries());
    }

    @Test
    void whenInspectLegacyArchiveThenDetectNoPrivateLibraries() throws Exception {
        var jar = new PluginJar(plugin());
        writeArchive(jar.getLibPath(), List.of("plugin.txt"), new byte[] { 1 });
        assertFalse(jar.hasPrivateLibraries());
    }

    @Test
    void whenInspectMalformedBundleThenRequireIsolatedRuntime() throws Exception {
        var jar = new PluginJar(plugin());
        writeArchive(jar.getLibPath(), List.of(PREFIX + "invalid.jar"), new byte[] { 1 });
        assertTrue(jar.hasPrivateLibraries());
        assertThrows(UncheckedIOException.class, PluginJar.isolated(plugin())::getPluginClassLoader);
    }

    @Test
    void whenOpenAndCloseBundleThenExtractedLibrariesBelongToActivation() throws Exception {
        Path archive = writeArchive(tempDir.resolve("plugin.jar"), List.of(PREFIX + "private.jar"), nestedJar());
        try (var first = PluginClassLoader.openBundled(archive, getClass().getClassLoader(), "probe");
             var second = PluginClassLoader.openBundled(archive, getClass().getClassLoader(), "probe")) {
            Path firstLibrary = libraryPath(first.getURLs());
            Path secondLibrary = libraryPath(second.getURLs());
            assertNotEquals(firstLibrary.getParent(), secondLibrary.getParent());
            assertTrue(Files.isRegularFile(firstLibrary));
            var firstType = first.loadClass(PrivateDependency.class.getName());
            var secondType = second.loadClass(PrivateDependency.class.getName());
            assertSame(first, firstType.getClassLoader());
            assertSame(second, secondType.getClassLoader());
            assertNotEquals(firstType, secondType);

            first.close();

            assertFalse(Files.exists(firstLibrary.getParent()));
            assertTrue(Files.isRegularFile(secondLibrary));
            assertSame(secondType, second.loadClass(PrivateDependency.class.getName()));
            second.close();
            assertFalse(Files.exists(secondLibrary.getParent()));
            assertTrue(Files.isRegularFile(archive));
        }
    }

    @Test
    void whenOpenIsolatedPluginJarThenUseBundledDependenciesAndReleaseFiles() throws Exception {
        var jar = PluginJar.isolated(plugin());
        writeArchive(jar.getLibPath(), List.of(PREFIX + "private.jar"), nestedJar());
        var loader = jar.getPluginClassLoader();
        Path library = libraryPath(loader.getURLs());
        try {
            assertSame(loader, loader.loadClass(PrivateDependency.class.getName()).getClassLoader());
            assertSame(loader, jar.getPluginClassLoader());
        } finally {
            jar.closeClassLoader();
        }
        assertFalse(Files.exists(library.getParent()));
        assertTrue(Files.exists(jar.getLibPath()));
    }

    @Test
    void whenOpenLegacyJarThenNoBundleIsRequired() throws Exception {
        var jar = new PluginJar(plugin());
        writeArchive(jar.getLibPath(), List.of("plugin.txt"), new byte[]{1});
        try {
            assertEquals(1, jar.getPluginClassLoader().getURLs().length);
        } finally {
            jar.closeClassLoader();
        }
        var isolated = PluginJar.isolated(plugin());
        assertThrows(UncheckedIOException.class, isolated::getPluginClassLoader);
    }

    @Test
    void whenBundleContainsTraversalEntryThenRejectAndCleanPartialExtraction() throws Exception {
        Path archive = writeArchive(tempDir.resolve("invalid.jar"),
                List.of(PREFIX + "valid.jar", PREFIX + "../escaped.jar"), nestedJar());
        assertThrows(IOException.class, () -> PluginPrivateLibraries.open(archive, extractionRoot));
        assertEmptyRoot();
        assertFalse(Files.exists(tempDir.resolve("escaped.jar")));
    }

    @Test
    void whenBundleContainsInvalidNestedJarThenRejectAndCleanExtraction() throws Exception {
        Path archive = writeArchive(tempDir.resolve("invalid.jar"), List.of(PREFIX + "invalid.jar"), new byte[]{1});
        assertThrows(IOException.class, () -> PluginPrivateLibraries.open(archive, extractionRoot));
        assertEmptyRoot();
    }

    @Test
    void whenBundleExceedsLibraryCountThenRejectAndCleanExtraction() throws Exception {
        List<String> entries = new ArrayList<>();
        for (int index = 0; index < 257; index++) {
            entries.add(PREFIX + "library-" + index + ".jar");
        }
        Path archive = writeArchive(tempDir.resolve("too-many.jar"), entries, nestedJar());
        assertThrows(IOException.class, () -> PluginPrivateLibraries.open(archive, extractionRoot));
        assertEmptyRoot();
    }

    @Test
    void whenCloseFailsThenRetryKeepsOwnedFilesUntilMetadataIsReleased() throws Exception {
        Path archive = writeArchive(tempDir.resolve("plugin.jar"), List.of(PREFIX + "private.jar"), nestedJar());
        try (var loader = PluginClassLoader.openBundled(archive, getClass().getClassLoader(), "probe")) {
            Path library = libraryPath(loader.getURLs());
            var type = loader.loadClass(PrivateDependency.class.getName());
            var attempts = new AtomicInteger();
            Consumer<Class<?>> action = candidate -> {
                if (candidate == type && attempts.incrementAndGet() == 1) {
                    throw new IllegalStateException("Metadata eviction failed");
                }
            };
            var registration = ReflectionCache.addClearAllAction(action);
            try {
                assertThrows(IllegalStateException.class, loader::close);
                assertTrue(Files.exists(library));
                loader.close();
                assertFalse(Files.exists(library.getParent()));
                loader.close();
                assertEquals(2, attempts.get());
            } finally {
                registration.remove();
            }
        }
    }

    @Test
    void whenDeletingOwnedDirectoryFailsThenRetryCompletesCleanup() throws Exception {
        Path archive = writeArchive(tempDir.resolve("plugin.jar"), List.of(PREFIX + "private.jar"), nestedJar());
        try (var libraries = PluginPrivateLibraries.open(archive, extractionRoot)) {
            Path library = Path.of(libraries.urls().getFirst().toURI());
            Path unexpected = Files.createDirectory(library.getParent().resolve("unexpected"));
            Path blocked = Files.writeString(unexpected.resolve("blocked"), "test");
            try {
                assertThrows(IOException.class, libraries::close);
            } finally {
                Files.deleteIfExists(blocked);
            }
            libraries.close();
            assertEmptyRoot();
        }
    }

    private void assertEmptyRoot() throws IOException {
        try (var files = Files.list(extractionRoot)) {
            assertEquals(0, files.count());
        }
    }

    private static PluginDTO plugin() {
        var plugin = new PluginDTO();
        plugin.setGroupId("org.pacos.plugin");
        plugin.setArtifactName("probe");
        plugin.setVersion("1.0");
        return plugin;
    }

    private static Path libraryPath(URL[] urls) throws Exception {
        assertEquals(2, urls.length);
        return Path.of(urls[1].toURI());
    }

    private static Path writeArchive(Path path, List<String> entries, byte[] bytes) throws IOException {
        Files.createDirectories(path.getParent());
        try (var output = new JarOutputStream(Files.newOutputStream(path))) {
            for (String entry : entries) {
                output.putNextEntry(new JarEntry(entry));
                output.write(bytes);
                output.closeEntry();
            }
        }
        return path;
    }

    private static byte[] nestedJar() throws IOException {
        var bytes = new ByteArrayOutputStream();
        try (var output = new JarOutputStream(bytes)) {
            String name = PrivateDependency.class.getName().replace('.', '/') + ".class";
            try (var input = PrivateDependency.class.getResourceAsStream("/" + name)) {
                output.putNextEntry(new JarEntry(name));
                input.transferTo(output);
                output.closeEntry();
            }
        }
        return bytes.toByteArray();
    }
}
