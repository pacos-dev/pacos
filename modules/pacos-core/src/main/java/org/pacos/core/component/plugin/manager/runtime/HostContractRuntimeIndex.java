package org.pacos.core.component.plugin.manager.runtime;

import java.io.IOException;
import java.net.JarURLConnection;
import java.net.URISyntaxException;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.jar.JarFile;
import java.util.regex.Pattern;

import org.pacos.core.component.plugin.manager.runtime.artifact.SharedContractArtifacts;
import org.pacos.core.component.plugin.manager.runtime.artifact.SharedHostContractIndex;

/** Resolves contract archives from the running platform class loader, including nested Boot libraries. */
final class HostContractRuntimeIndex {

    private final SharedHostContractIndex index;
    private final List<Path> copies;

    private HostContractRuntimeIndex(SharedHostContractIndex index, List<Path> copies) {
        this.index = index;
        this.copies = List.copyOf(copies);
    }

    static HostContractRuntimeIndex create(ClassLoader loader) throws IOException {
        return create(loader, null);
    }

    /** Adds a test contract archive to the same owned index and cleanup lifecycle. */
    // Class loading can raise LinkageError; cleanup must precede propagation of any Error.
    @SuppressWarnings("java:S1181")
    static HostContractRuntimeIndex create(ClassLoader loader, SharedHostContractIndex.Artifact additional)
            throws IOException {
        List<Path> copies = new ArrayList<>();
        if (additional != null) {
            copies.add(additional.path());
        }
        try {
            SharedHostContractIndex index = buildIndex(loader, copies);
            if (additional != null) {
                List<SharedHostContractIndex.Artifact> artifacts = new ArrayList<>(index.artifacts());
                artifacts.add(additional);
                index = SharedHostContractIndex.create(artifacts);
            }
            return new HostContractRuntimeIndex(index, copies);
        } catch (IOException | RuntimeException | Error failure) {
            for (Path copy : copies) {
                try {
                    deleteCopy(copy);
                } catch (IOException cleanupFailure) {
                    failure.addSuppressed(cleanupFailure);
                }
            }
            throw failure;
        }
    }

    private static SharedHostContractIndex buildIndex(ClassLoader loader, List<Path> copies) throws IOException {
        List<URL> manifests = Collections.list(loader.getResources("META-INF/MANIFEST.MF"));
        Map<String, Path> archives = new LinkedHashMap<>();
        for (String id : SharedContractArtifacts.IDS) {
            archives.put(id, resolveArchive(loader, id, manifests, copies));
        }
        return SharedContractArtifacts.create(archives);
    }

    private static Path resolveArchive(ClassLoader loader, String id, List<URL> manifests, List<Path> copies)
            throws IOException {
        Path witnessed = witnessedSource(loader, id, copies);
        if (witnessed != null && Files.isDirectory(witnessed)) {
            return witnessed;
        }
        List<URL> matching = findMatchingManifests(id, manifests);
        if (matching.size() > 1) {
            matching = findGroupMatches(id, matching);
        }
        if (matching.size() != 1) {
            throw new IOException("Expected one host shared contract " + id + ", found " + matching);
        }
        Path archive = source(matching.getFirst(), id, copies);
        if (witnessed != null && !archive.equals(witnessed)) {
            if (Files.mismatch(witnessed, archive) != -1) {
                throw new IOException("Host shared contract " + id + " witness source differs from archive");
            }
            if (copies.contains(witnessed)) {
                deleteCopy(witnessed);
                copies.remove(witnessed);
            }
        }
        return archive;
    }

    private static List<URL> findMatchingManifests(String id, List<URL> manifests) throws IOException {
        String artifact = id.substring(id.indexOf(':') + 1);
        Pattern filenamePattern = Pattern.compile(Pattern.quote(artifact) + "-[0-9][A-Za-z0-9._+-]*\\.jar");
        List<URL> matching = new ArrayList<>();
        for (URL manifest : manifests) {
            var opened = manifest.openConnection();
            opened.setUseCaches(false);
            if (opened instanceof JarURLConnection connection) {
                String location = connection.getJarFileURL().toExternalForm();
                String filename = location.substring(location.lastIndexOf('/') + 1);
                if (filenamePattern.matcher(filename).matches()) {
                    matching.add(manifest);
                }
            }
        }
        return matching;
    }

    // JAR entry paths use '/' independently of the operating system.
    @SuppressWarnings("java:S1075")
    private static List<URL> findGroupMatches(String id, List<URL> matching) throws IOException {
        String[] groupParts = id.substring(0, id.indexOf(':')).split("\\.");
        String groupPath = groupParts[0] + "/" + groupParts[1] + "/";
        List<URL> groupMatches = new ArrayList<>();
        for (URL manifest : matching) {
            var connection = (JarURLConnection) manifest.openConnection();
            connection.setUseCaches(false);
            try (JarFile jar = connection.getJarFile()) {
                if (jar.stream().anyMatch(entry -> entry.getName().startsWith(groupPath)
                        && entry.getName().endsWith(".class"))) {
                    groupMatches.add(manifest);
                }
            }
        }
        return groupMatches;
    }

    // JAR entry paths use '/' independently of the operating system.
    @SuppressWarnings("java:S1075")
    private static Path witnessedSource(ClassLoader loader, String id, List<Path> copies) throws IOException {
        String witness = switch (id) {
            case "org.pacos:pacos-base" -> "org/pacos/base/window/config/WindowConfig.class";
            case "org.pacos:pacos-common" -> "org/pacos/common/data/HasId.class";
            case "org.pacos:pacos-core" -> "org/pacos/core/component/plugin/manager/PluginLifecycle.class";
            case "org.pacos:pacos-config" -> "org/pacos/config/property/WorkingDir.class";
            case "org.pacos:pacos-theme" -> "org/pacos/theme/PacosColor.class";
            case "org.vaadin.addons.variable:variable-field" ->
                    "org/vaadin/addons/variablefield/provider/VariableProvider.class";
            default -> null;
        };
        URL resource = witness == null ? null : loader.getResource(witness);
        if (resource == null) {
            return null;
        }
        if ("file".equals(resource.getProtocol())) {
            try {
                Path path = Path.of(resource.toURI());
                for (int i = 0; i < witness.split("/").length; i++) {
                    path = path.getParent();
                }
                return path;
            } catch (URISyntaxException failure) {
                throw new IOException("Invalid host class resource " + resource, failure);
            }
        }
        return source(resource, id, copies);
    }

    private static Path source(URL metadata, String id, List<Path> copies) throws IOException {
        var opened = metadata.openConnection();
        opened.setUseCaches(false);
        if (!(opened instanceof JarURLConnection connection)) {
            throw new IOException("Unsupported host contract source for " + id + ": " + metadata);
        }
        URL archive = connection.getJarFileURL();
        if ("file".equals(archive.getProtocol())) {
            try {
                return Path.of(archive.toURI());
            } catch (URISyntaxException failure) {
                throw new IOException("Invalid host archive " + archive, failure);
            }
        }
        if ("nested".equals(archive.getProtocol())) {
            return copyNestedArchive(archive, copies);
        }
        throw new IOException("Host contract archive is not a filesystem archive: " + archive);
    }

    // JAR entry paths use '/' independently of the operating system.
    // Only platform-supplied Boot archives are copied. Files.createTempDirectory creates a
    // unique directory with POSIX owner-only access (0700); the fixed-name file is created
    // without replacement inside that directory and deleted when the host index closes.
    @SuppressWarnings({"java:S1075", "java:S5443"})
    private static Path copyNestedArchive(URL archive, List<Path> copies) throws IOException {
        String location = archive.toExternalForm().substring("nested:".length());
        int boundary = location.indexOf("/!");
        if (boundary < 0) {
            throw new IOException("Invalid nested host archive " + archive);
        }
        Path outer = Path.of(location.substring(0, boundary));
        String entryName = location.substring(boundary + 2);
        try (JarFile jar = new JarFile(outer.toFile())) {
            var entry = jar.getJarEntry(entryName);
            if (entry == null) {
                throw new IOException("Missing nested host archive " + entryName + " in " + outer);
            }
            // NIO creates a unique directory with restrictive permissions on POSIX.
            // Copy to a fixed name and fail if it already exists.
            Path directory = Files.createTempDirectory("pacos-host-contract-");
            Path copy = directory.resolve("contract.jar");
            copies.add(copy);
            directory.toFile().deleteOnExit();
            copy.toFile().deleteOnExit();
            try (var input = jar.getInputStream(entry)) {
                Files.copy(input, copy);
            }
            return copy;
        }
    }

    private static void deleteCopy(Path copy) throws IOException {
        Files.deleteIfExists(copy);
        Files.deleteIfExists(copy.getParent());
    }

    SharedHostContractIndex index() {
        return index;
    }

    void close() throws IOException {
        IOException failure = null;
        for (Path copy : copies) {
            try {
                deleteCopy(copy);
            }
            catch (IOException cause) {
                if (failure == null) failure = cause;
                else failure.addSuppressed(cause);
            }
        }
        if (failure != null) throw failure;
    }
}
