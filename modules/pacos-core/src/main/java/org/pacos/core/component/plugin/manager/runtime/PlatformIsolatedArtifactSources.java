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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.HashSet;
import java.util.jar.JarFile;
import java.util.regex.Pattern;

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
            List<String> lines = new String(input.readAllBytes(), StandardCharsets.UTF_8).lines().toList();
            if (lines.isEmpty() || !"version=1".equals(lines.getFirst()))
                throw new IOException("Unsupported platform isolated artifact catalog");
            List<String> ids = lines.subList(1, lines.size());
            if (ids.isEmpty() || ids.stream().anyMatch(id -> !id.matches("[A-Za-z0-9_.-]+:[A-Za-z0-9_.-]+"))
                    || new HashSet<>(ids).size() != ids.size())
                throw new IOException("Invalid platform isolated artifact catalog");
            return List.copyOf(ids);
        }
    }

    /** IDE/classpath mode. The supplied paths are the actual resolved runtime classpath. */
    public static PlatformIsolatedArtifactSources fromClasspath(List<Path> classpath) throws IOException {
        Map<String, Path> found = new LinkedHashMap<>();
        List<Path> paths = classpath.stream().map(path -> path.toAbsolutePath().normalize()).toList();
        for (String id : catalog()) {
            String artifact = id.substring(id.indexOf(':') + 1);
            List<Path> matches = paths.stream().filter(path -> matches(artifact, path.getFileName().toString())).toList();
            if (matches.size() != 1) throw new IOException("Expected one platform isolated artifact " + id
                    + " on classpath, found " + matches);
            Path source = matches.getFirst();
            validate(id, source);
            found.put(id, source);
        }
        return new PlatformIsolatedArtifactSources(found, null);
    }

    /** Discover ordinary classpath JARs without reading their Maven metadata. */
    public static PlatformIsolatedArtifactSources fromClassLoader(ClassLoader loader) throws IOException {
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
        return fromClasspath(paths.stream().distinct().toList());
    }

    /** Select the packaged engine or ordinary IDE classpath from the running host loader. */
    public static PlatformIsolatedArtifactSources fromRuntime(ClassLoader loader, Path temporaryRoot) throws IOException {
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
        return engine == null ? fromClassLoader(loader) : fromEngine(engine, temporaryRoot);
    }

    /** Packaged engine mode. Extract once per host source set, never once per activation. */
    public static PlatformIsolatedArtifactSources fromEngine(Path engine, Path temporaryRoot) throws IOException {
        Path directory = Files.createTempDirectory(temporaryRoot, "pacos-platform-isolated-");
        try {
            Map<String, Path> found = new LinkedHashMap<>();
            try (JarFile jar = new JarFile(engine.toFile(), true)) {
                List<String> entries = jar.stream().filter(entry -> !entry.isDirectory()
                        && entry.getName().startsWith(BOOT_LIB)).map(entry -> entry.getName()).toList();
                for (String id : catalog()) {
                    String artifact = id.substring(id.indexOf(':') + 1);
                    List<String> matches = entries.stream().filter(entry -> matches(artifact,
                            entry.substring(BOOT_LIB.length()))).toList();
                    if (matches.size() != 1) throw new IOException("Expected one platform isolated artifact " + id
                            + " in engine, found " + matches);
                    String entry = matches.getFirst();
                    Path target = directory.resolve(entry.substring(BOOT_LIB.length()));
                    try (InputStream input = jar.getInputStream(jar.getJarEntry(entry))) {
                        Files.copy(input, target);
                    }
                    validate(id, target);
                    found.put(id, target);
                }
            }
            return new PlatformIsolatedArtifactSources(found, directory);
        } catch (IOException | RuntimeException | Error failure) {
            try { delete(directory); }
            catch (IOException cleanupFailure) { failure.addSuppressed(cleanupFailure); }
            throw failure;
        }
    }

    private static boolean matches(String artifact, String filename) {
        return Pattern.matches(Pattern.quote(artifact) + "-[0-9][A-Za-z0-9._+-]*\\.jar", filename);
    }

    private static void validate(String id, Path source) throws IOException {
        if (!Files.isRegularFile(source)) throw new IOException("Missing platform isolated archive " + id + " at " + source);
        try (JarFile ignored = new JarFile(source.toFile(), true)) {
            PluginArtifactIndex.create(List.of(source));
        } catch (IOException | RuntimeException failure) {
            throw new IOException("Invalid platform isolated archive " + id + " at " + source, failure);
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
