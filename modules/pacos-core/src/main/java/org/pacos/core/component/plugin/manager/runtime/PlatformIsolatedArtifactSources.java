package org.pacos.core.component.plugin.manager.runtime;

import java.io.IOException;
import java.io.InputStream;
import java.net.JarURLConnection;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.jar.JarFile;
import java.util.zip.ZipEntry;

import org.pacos.core.component.plugin.manager.runtime.artifact.PluginArtifactIndex;

/** Host-owned, immutable sources for libraries defined separately by each plugin loader. */
public final class PlatformIsolatedArtifactSources implements AutoCloseable {

    private static final String CATALOG = "/META-INF/pacos/platform-isolated-artifacts-v1.txt";
    private static final String BOOT_LIB = "BOOT-INF/lib/";
    private final Map<String, Path> archives;
    private final Path extraction;
    private boolean closed;

    private PlatformIsolatedArtifactSources(Map<String, Path> archives, Path extraction) {
        this.archives = Collections.unmodifiableMap(new LinkedHashMap<>(archives));
        this.extraction = extraction;
    }

    public static List<String> catalog() throws IOException {
        try (InputStream input = PlatformIsolatedArtifactSources.class.getResourceAsStream(CATALOG)) {
            if (input == null) throw new IOException("Missing platform isolated artifact catalog");
            return List.copyOf(org.pacos.config.packaging.PlatformIsolatedCatalog.parseIds(
                    new String(input.readAllBytes(), StandardCharsets.UTF_8).lines().toList()));
        }
    }

    /** Exact versions of the host-provided private runtime archives. */
    static Map<String, String> versions() throws IOException {
        return org.pacos.config.packaging.PlatformIsolatedCatalog.versions(new HashSet<>(catalog()));
    }

    /** IDE/classpath mode. The supplied paths are the actual resolved runtime classpath. */
    public static PlatformIsolatedArtifactSources fromClasspath(List<Path> classpath) throws IOException {
        Map<String, Path> found = new LinkedHashMap<>();
        Map<String, String> versions = versions();
        List<Path> paths = classpath.stream().map(path -> path.toAbsolutePath().normalize()).toList();
        for (String id : catalog()) {
            String artifact = id.substring(id.indexOf(':') + 1);
            List<Path> matches = paths.stream().filter(path -> matches(artifact, path.getFileName().toString())).toList();
            Path source = requireSingleMatch(id, matches, "on classpath");
            if (found.containsValue(source)) {
                throw new IOException("Ambiguous platform isolated archive ownership: " + source);
            }
            validate(id, versions.get(id), source);
            found.put(id, source);
        }
        return new PlatformIsolatedArtifactSources(found, null);
    }

    /** Discover ordinary classpath JARs without reading their Maven metadata. */
    public static PlatformIsolatedArtifactSources fromClassLoader(ClassLoader loader) throws IOException {
        List<Path> paths = discoverLoaderPaths(loader);
        addManifestPaths(loader, paths);
        return fromClasspath(paths.stream().distinct().toList());
    }

    private static List<Path> discoverLoaderPaths(ClassLoader loader) throws IOException {
        List<Path> paths = new ArrayList<>();
        for (ClassLoader current = loader; current != null; current = current.getParent()) {
            if (current instanceof URLClassLoader urls) {
                for (URL url : urls.getURLs()) {
                    if ("file".equals(url.getProtocol())) {
                        try { paths.add(Path.of(url.toURI())); }
                        catch (java.net.URISyntaxException failure) {
                            throw new IOException("Invalid classpath URL " + url, failure);
                        }
                    }
                }
            }
        }
        return paths;
    }

    private static void addManifestPaths(ClassLoader loader, List<Path> paths) throws IOException {
        var resources = loader.getResources("META-INF/MANIFEST.MF");
        while (resources.hasMoreElements()) {
            URL resource = resources.nextElement();
            var opened = resource.openConnection();
            opened.setUseCaches(false);
            if (opened instanceof JarURLConnection connection
                    && "file".equals(connection.getJarFileURL().getProtocol())) {
                try {
                    paths.add(Path.of(connection.getJarFileURL().toURI()));
                } catch (java.net.URISyntaxException failure) {
                    throw new IOException("Invalid classpath archive URL " + resource, failure);
                }
            }
        }
    }

    /** Select the packaged engine or ordinary IDE classpath from the running host loader. */
    public static PlatformIsolatedArtifactSources fromRuntime(ClassLoader loader, Path temporaryRoot) throws IOException {
        Path engine = findEngine(loader);
        return engine == null ? fromClassLoader(loader) : fromEngine(engine, temporaryRoot);
    }

    private static Path findEngine(ClassLoader loader) throws IOException {
        var resources = loader.getResources("META-INF/MANIFEST.MF");
        Path engine = null;
        while (resources.hasMoreElements()) {
            var opened = resources.nextElement().openConnection();
            opened.setUseCaches(false);
            if (opened instanceof JarURLConnection connection
                    && "nested".equals(connection.getJarFileURL().getProtocol())) {
                String location = connection.getJarFileURL().toExternalForm().substring("nested:".length());
                int boundary = location.indexOf("/!");
                if (boundary < 0) throw new IOException("Invalid nested platform archive " + location);
                Path candidate = Path.of(location.substring(0, boundary));
                if (engine != null && !engine.equals(candidate))
                    throw new IOException("Multiple packaged engine archives on host classpath");
                engine = candidate;
            }
        }
        return engine;
    }

    /** Packaged engine mode. Extract once per host source set, never once per activation. */
    // Archive loading and indexing can fail with Error. Discard the partial extraction before rethrowing.
    @SuppressWarnings("java:S1181")
    public static PlatformIsolatedArtifactSources fromEngine(Path engine, Path temporaryRoot) throws IOException {
        Path directory = Files.createTempDirectory(temporaryRoot, "pacos-platform-isolated-");
        try {
            return new PlatformIsolatedArtifactSources(extractEngineArchives(engine, directory), directory);
        } catch (IOException | RuntimeException | Error failure) {
            try {
                delete(directory);
            } catch (IOException cleanupFailure) {
                failure.addSuppressed(cleanupFailure);
            }
            throw failure;
        }
    }

    private static Map<String, Path> extractEngineArchives(Path engine, Path directory) throws IOException {
        Map<String, Path> found = new LinkedHashMap<>();
        Map<String, String> versions = versions();
        try (JarFile jar = new JarFile(engine.toFile(), true)) {
            List<String> entries = jar.stream().filter(entry -> !entry.isDirectory()
                    && entry.getName().startsWith(BOOT_LIB)).map(ZipEntry::getName).toList();
            for (String id : catalog()) {
                String entry = resolveEngineEntry(id, entries);
                if (found.values().stream().anyMatch(path -> path.getFileName().toString()
                        .equals(entry.substring(BOOT_LIB.length())))) {
                    throw new IOException("Ambiguous platform isolated archive ownership: " + entry);
                }
                Path root = directory.toAbsolutePath().normalize();
                Path target = root.resolve(entry.substring(BOOT_LIB.length())).normalize();
                if (!target.startsWith(root) || !root.equals(target.getParent())) {
                    throw new IOException("Invalid platform isolated archive extraction path: " + entry);
                }
                try (InputStream input = jar.getInputStream(jar.getJarEntry(entry))) {
                    Files.copy(input, target);
                }
                validate(id, versions.get(id), target);
                found.put(id, target);
            }
        }
        return found;
    }

    private static String resolveEngineEntry(String id, List<String> entries) throws IOException {
        String artifact = id.substring(id.indexOf(':') + 1);
        List<String> matches = entries.stream()
                .filter(entry -> matches(artifact, entry.substring(BOOT_LIB.length()))).toList();
        return requireSingleMatch(id, matches, "in engine");
    }

    private static <T> T requireSingleMatch(String id, List<T> matches, String location) throws IOException {
        if (matches.size() != 1) {
            throw new IOException("Expected one platform isolated artifact " + id + " " + location + ", found " + matches);
        }
        return matches.getFirst();
    }

    private static boolean matches(String artifact, String filename) {
        return org.pacos.config.packaging.PlatformIsolatedCatalog.matchesArchiveName("unused:" + artifact, filename);
    }

    private static void validate(String id, String version, Path source) throws IOException {
        if (!Files.isRegularFile(source)) throw new IOException("Missing platform isolated archive " + id + " at " + source);
        String expected = org.pacos.config.packaging.PlatformIsolatedCatalog.archiveName(id, version);
        if (!expected.equals(source.getFileName().toString())) {
            throw new IOException("Platform isolated version mismatch for " + id + ": expected "
                    + expected + ", found " + source.getFileName());
        }
        try (JarFile jar = new JarFile(source.toFile(), true)) {
            try (InputStream input = Files.newInputStream(source)) {
                org.pacos.config.packaging.PlatformIsolatedCatalog.validateArchiveMetadata(id, version, input);
            }
            PluginArtifactIndex.create(List.of(source));
        } catch (IOException | RuntimeException failure) {
            throw new IOException("Invalid platform isolated archive " + id + " at " + source + ": " + failure.getMessage(), failure);
        }
    }

    public synchronized List<Path> orderedArchives() {
        if (closed) throw new IllegalStateException("Platform isolated sources are closed");
        return List.copyOf(archives.values());
    }

    public synchronized Map<String, Path> archives() {
        if (closed) throw new IllegalStateException("Platform isolated sources are closed");
        return archives;
    }

    @Override public synchronized void close() throws IOException {
        if (closed) return;
        if (extraction != null) delete(extraction);
        closed = true;
    }

    private static void delete(Path directory) throws IOException {
        if (!Files.exists(directory)) return;
        try (var paths = Files.walk(directory)) {
            for (Path path : paths.sorted(java.util.Comparator.reverseOrder()).toList()) Files.deleteIfExists(path);
        }
    }
}
