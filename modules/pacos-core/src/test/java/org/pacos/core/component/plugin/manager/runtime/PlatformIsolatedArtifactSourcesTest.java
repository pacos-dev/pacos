package org.pacos.core.component.plugin.manager.runtime;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.lang.ref.WeakReference;
import java.net.URI;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.jar.JarFile;
import java.util.jar.JarOutputStream;
import java.util.zip.ZipEntry;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PlatformIsolatedArtifactSourcesTest {

    @TempDir Path temp;

    @Test
    void whenResolvePlatformArtifactsThenIncludeSpringDataQueryParser() throws Exception {
        try (var sources = PlatformIsolatedArtifactSources.fromRuntime(getClass().getClassLoader(), temp)) {
            Path parser = sources.archives().get("org.antlr:antlr4-runtime");
            assertNotNull(parser);
            try (var archive = new JarFile(parser.toFile())) {
                assertNotNull(archive.getJarEntry("org/antlr/v4/runtime/tree/ParseTree.class"));
            }
        }
    }

    @Test
    void whenEngineContainsAllCatalogArchivesThenExtractAndReleaseThem() throws IOException {
        Path engine = temp.resolve("engine.jar");
        List<String> catalog = PlatformIsolatedArtifactSources.catalog();
        var archive = new ByteArrayOutputStream();
        try (var jar = new JarOutputStream(archive)) {
            jar.putNextEntry(new ZipEntry("fixture.txt"));
            jar.write(42);
        }
        try (var jar = new JarOutputStream(Files.newOutputStream(engine))) {
            for (String id : catalog) {
                String artifact = id.substring(id.indexOf(':') + 1);
                jar.putNextEntry(new ZipEntry("BOOT-INF/lib/" + artifact + "-" + PlatformIsolatedArtifactSources.versions().get(id) + ".jar"));
                archive.writeTo(jar);
            }
        }

        Path extraction;
        var sources = PlatformIsolatedArtifactSources.fromEngine(engine, temp);
        try (sources) {
            assertEquals(catalog, new ArrayList<>(sources.archives().keySet()));
            Path firstArchive = sources.orderedArchives().getFirst();
            extraction = firstArchive.getParent();
            assertEquals(temp, extraction.getParent());
            try (var jar = new JarFile(firstArchive.toFile());
                 var content = jar.getInputStream(jar.getJarEntry("fixture.txt"))) {
                assertEquals(42, content.read());
            }
        }

        sources.close();
        assertFalse(Files.exists(extraction));
        assertThrows(IllegalStateException.class, sources::archives);
        assertThrows(IllegalStateException.class, sources::orderedArchives);
    }

    @Test
    void resolvesCompleteIdeClasspathAndIndependentDefinitions() throws Exception {
        try (var sources = PlatformIsolatedArtifactSources.fromClassLoader(getClass().getClassLoader())) {
            assertEquals(PlatformIsolatedArtifactSources.catalog(), new ArrayList<>(sources.archives().keySet()));
            URL[] urls = sources.orderedArchives().stream().map(path -> {
                try { return path.toUri().toURL(); }
                catch (Exception failure) { throw new IllegalStateException(failure); }
            }).toArray(URL[]::new);
            var policy = PluginClassLoadingPolicy.isolated("fixture");
            try (var first = new PluginClassLoader(urls, getClass().getClassLoader(), policy);
                 var second = new PluginClassLoader(urls, getClass().getClassLoader(), policy)) {
                Class<?> firstSpring = first.loadClass("org.springframework.core.ResolvableType");
                Class<?> secondSpring = second.loadClass("org.springframework.core.ResolvableType");
                assertNotSame(firstSpring, secondSpring);
                assertSame(first, firstSpring.getClassLoader());
                assertSame(second, secondSpring.getClassLoader());
                assertSame(first.loadClass("com.vaadin.flow.component.Component"),
                        second.loadClass("com.vaadin.flow.component.Component"));
                var cache = firstSpring.getDeclaredField("cache");
                cache.setAccessible(true);
                var secondCache = secondSpring.getDeclaredField("cache");
                secondCache.setAccessible(true);
                assertNotSame(cache.get(null), secondCache.get(null));
                first.close();
                assertSame(secondSpring, second.loadClass(secondSpring.getName()));
            }
            for (int i = 0; i < 3; i++) {
                try (var loader = new PluginClassLoader(urls, getClass().getClassLoader(), policy)) {
                    assertSame(loader, loader.loadClass("org.springframework.core.ResolvableType").getClassLoader());
                }
            }
        }
    }

    // Garbage collection is asynchronous and does not expose a deterministic
    // completion signal. Bounded polling is required to observe classloader reclamation.
    @SuppressWarnings("java:S2925")
    @Test
    void retiredLoadersHaveNoStrongHostReferences() throws Exception {
        try (var sources = PlatformIsolatedArtifactSources.fromClassLoader(getClass().getClassLoader())) {
            URL[] urls = sources.orderedArchives().stream().map(path -> {
                try { return path.toUri().toURL(); }
                catch (Exception failure) { throw new IllegalStateException(failure); }
            }).toArray(URL[]::new);
            List<WeakReference<ClassLoader>> retired = new ArrayList<>();
            for (int i = 0; i < 4; i++) retired.add(retire(urls));
            for (int i = 0; i < 20 && retired.stream().anyMatch(reference -> reference.get() != null); i++) {
                System.gc();
                TimeUnit.MILLISECONDS.sleep(50);
            }
            assertTrue(retired.stream().allMatch(reference -> reference.get() == null),
                    "A retired plugin loader remains strongly reachable");
        }
    }

    private static WeakReference<ClassLoader> retire(URL[] urls) throws Exception {
        var loader = new PluginClassLoader(urls, PlatformIsolatedArtifactSourcesTest.class.getClassLoader(),
                PluginClassLoadingPolicy.isolated("fixture"));
        loader.loadClass("org.springframework.core.ResolvableType");
        loader.close();
        return new WeakReference<>(loader);
    }

    @Test
    @EnabledIfSystemProperty(named = "pacos.test.engineJar", matches = ".+")
    void resolvesRuntimeNestedEngineClasspath() throws Exception {
        Path engine = Path.of(System.getProperty("pacos.test.engineJar"));
        org.springframework.boot.loader.net.protocol.Handlers.register();
        URL nested = URI.create("jar:nested:" + engine.toAbsolutePath()
                + "/!BOOT-INF/lib/spring-core-7.1.0.jar!/").toURL();
        try (var loader = new org.springframework.boot.loader.launch.LaunchedClassLoader(false,
                new URL[]{nested}, getClass().getClassLoader());
             var sources = PlatformIsolatedArtifactSources.fromRuntime(loader, temp)) {
            assertEquals(PlatformIsolatedArtifactSources.catalog(), new ArrayList<>(sources.archives().keySet()));
            assertTrue(sources.orderedArchives().getFirst().startsWith(temp),
                    () -> "Selected " + sources.orderedArchives().getFirst() + " from " + nested);
        }
    }

    @Test
    @EnabledIfSystemProperty(named = "pacos.test.engineJar", matches = ".+")
    void resolvesCompletePackagedEngineAndReleasesExtraction() throws Exception {
        Path engine = Path.of(System.getProperty("pacos.test.engineJar"));
        Path extraction;
        try (var sources = PlatformIsolatedArtifactSources.fromEngine(engine, temp)) {
            assertEquals(PlatformIsolatedArtifactSources.catalog(), new ArrayList<>(sources.archives().keySet()));
            extraction = sources.orderedArchives().getFirst().getParent();
            assertTrue(Files.isRegularFile(sources.archives().get("org.springframework:spring-core")));
            URL[] urls = sources.orderedArchives().stream().map(path -> {
                try { return path.toUri().toURL(); }
                catch (Exception failure) { throw new IllegalStateException(failure); }
            }).toArray(URL[]::new);
            var policy = PluginClassLoadingPolicy.isolated("fixture");
            try (var first = new PluginClassLoader(urls, getClass().getClassLoader(), policy);
                 var second = new PluginClassLoader(urls, getClass().getClassLoader(), policy)) {
                assertNotSame(first.loadClass("org.springframework.core.ResolvableType"),
                        second.loadClass("org.springframework.core.ResolvableType"));
                assertSame(first.loadClass("org.pacos.base.window.config.WindowConfig"),
                        second.loadClass("org.pacos.base.window.config.WindowConfig"));
                first.close();
                assertSame(second, second.loadClass("org.springframework.core.ResolvableType").getClassLoader());
            }
        }
        assertFalse(Files.exists(extraction));
    }

    @Test
    void rejectsMissingDuplicateAndInvalidClasspathArtifacts() throws Exception {
        IOException missing = assertThrows(IOException.class,
                () -> PlatformIsolatedArtifactSources.fromClasspath(List.of()));
        assertTrue(missing.getMessage().contains("Expected one platform isolated artifact"));
        Path invalid = temp.resolve("HikariCP-7.1.0.jar");
        Files.writeString(invalid, "not a jar");
        var catalog = PlatformIsolatedArtifactSources.catalog();
        assertTrue(catalog.contains("com.zaxxer:HikariCP"));
        List<Path> classpath = new ArrayList<>();
        try (var valid = PlatformIsolatedArtifactSources.fromClassLoader(getClass().getClassLoader())) {
            classpath.addAll(valid.orderedArchives());
        }
        classpath.removeIf(path -> path.getFileName().toString().startsWith("HikariCP-"));
        classpath.add(invalid);
        IOException corrupt = assertThrows(IOException.class,
                () -> PlatformIsolatedArtifactSources.fromClasspath(classpath));
        assertTrue(corrupt.getMessage().contains("Invalid platform isolated archive"));
        try (JarOutputStream output = new JarOutputStream(Files.newOutputStream(invalid))) {
            // Closing the stream creates the empty JAR used to test duplicate sources.
        }
        classpath.add(invalid);
        IOException duplicate = assertThrows(IOException.class,
                () -> PlatformIsolatedArtifactSources.fromClasspath(classpath));
        assertTrue(duplicate.getMessage().contains("Expected one platform isolated artifact"));
    }

    @Test
    void whenResolveClasspathWithWrongVersionThenRejectArchive() throws Exception {
        List<Path> classpath = new ArrayList<>();
        try (var valid = PlatformIsolatedArtifactSources.fromClassLoader(getClass().getClassLoader())) {
            classpath.addAll(valid.orderedArchives());
        }
        Path original = classpath.stream().filter(path -> path.getFileName().toString().startsWith("HikariCP-"))
                .findFirst().orElseThrow();
        Path wrong = Files.copy(original, temp.resolve("HikariCP-0.0.jar"));
        classpath.remove(original);
        classpath.add(wrong);
        IOException failure = assertThrows(IOException.class,
                () -> PlatformIsolatedArtifactSources.fromClasspath(classpath));
        assertTrue(failure.getMessage().contains("Platform isolated version mismatch"));
    }

    @Test
    void whenResolveArchiveWithWrongMavenMetadataThenRejectArchive() throws Exception {
        String id = "com.zaxxer:HikariCP";
        String version = PlatformIsolatedArtifactSources.versions().get(id);
        Path wrong = temp.resolve("HikariCP-" + version + ".jar");
        try (var jar = new JarOutputStream(Files.newOutputStream(wrong))) {
            jar.putNextEntry(new ZipEntry("META-INF/maven/com.zaxxer/HikariCP/pom.properties"));
            jar.write("groupId=com.zaxxer\nartifactId=HikariCP\nversion=0.0\n"
                    .getBytes(java.nio.charset.StandardCharsets.UTF_8));
        }
        IOException failure = assertThrows(IOException.class,
                () -> PlatformIsolatedArtifactSources.fromClasspath(List.of(wrong)));
        assertTrue(failure.getMessage().contains("Maven metadata mismatch"));
    }

    @Test
    void rejectsIncompleteEngineAndRemovesPartialExtraction() throws Exception {
        Path engine = temp.resolve("incomplete-engine.jar");
        try (JarOutputStream ignored = new JarOutputStream(Files.newOutputStream(engine))) {
            // The empty engine intentionally has no platform libraries.
        }
        IOException failure = assertThrows(IOException.class,
                () -> PlatformIsolatedArtifactSources.fromEngine(engine, temp));
        assertTrue(failure.getMessage().contains("Expected one platform isolated artifact"));
        try (var paths = Files.list(temp)) {
            assertEquals(List.of(engine), paths.toList());
        }
    }

    @Test
    void whenEngineContainsTraversalEntryThenRejectAndCleanExtraction() throws IOException {
        Path engine = temp.resolve("unsafe-engine.jar");
        String id = PlatformIsolatedArtifactSources.catalog().getFirst();
        String artifact = id.substring(id.indexOf(':') + 1);
        try (var jar = new JarOutputStream(Files.newOutputStream(engine))) {
            jar.putNextEntry(new ZipEntry("BOOT-INF/lib/../" + artifact + "-" + PlatformIsolatedArtifactSources.versions().get(id) + ".jar"));
            jar.write(42);
        }
        assertThrows(IOException.class, () -> PlatformIsolatedArtifactSources.fromEngine(engine, temp));
        try (var paths = Files.list(temp)) {
            assertEquals(List.of(engine), paths.toList());
        }
    }
}
