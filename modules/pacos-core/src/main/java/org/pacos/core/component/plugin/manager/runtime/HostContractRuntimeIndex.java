package org.pacos.core.component.plugin.manager.runtime;

import java.io.IOException;
import java.net.JarURLConnection;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.List;
import java.util.jar.JarFile;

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
        Map<String, Path> archives = new LinkedHashMap<>();
        List<Path> copies = new ArrayList<>();
        try {
            List<URL> manifests = new ArrayList<>();
            var resources = loader.getResources("META-INF/MANIFEST.MF");
            while (resources.hasMoreElements()) manifests.add(resources.nextElement());
            for (String id : SharedContractArtifacts.IDS) {
                Path witnessed = witnessedSource(loader, id, copies);
                if (witnessed != null && Files.isDirectory(witnessed)) {
                    archives.put(id, witnessed);
                    continue;
                }
                String artifact = id.substring(id.indexOf(':') + 1);
                List<URL> matching = new ArrayList<>();
                for (URL manifest : manifests) {
                    var opened = manifest.openConnection();
                    opened.setUseCaches(false);
                    if (opened instanceof JarURLConnection connection) {
                        String filename = connection.getJarFileURL().toExternalForm();
                        filename = filename.substring(filename.lastIndexOf('/') + 1);
                        if (filename.matches(java.util.regex.Pattern.quote(artifact)
                                + "-[0-9][A-Za-z0-9._+-]*\\.jar")) matching.add(manifest);
                    }
                }
                if (matching.size() > 1) {
                    String[] groupParts = id.substring(0, id.indexOf(':')).split("\\.");
                    String groupPath = groupParts[0] + "/" + groupParts[1] + "/";
                    List<URL> groupMatches = new ArrayList<>();
                    for (URL manifest : matching) {
                        var connection = (JarURLConnection) manifest.openConnection();
                        connection.setUseCaches(false);
                        try (JarFile jar = connection.getJarFile()) {
                            if (jar.stream().anyMatch(entry -> entry.getName().startsWith(groupPath)
                                    && entry.getName().endsWith(".class"))) groupMatches.add(manifest);
                        }
                    }
                    matching = groupMatches;
                }
                if (matching.size() != 1)
                    throw new IOException("Expected one host shared contract " + id + ", found " + matching);
                Path archive = source(matching.getFirst(), id, copies);
                if (witnessed != null && !archive.equals(witnessed)) {
                    if (Files.mismatch(witnessed, archive) != -1)
                        throw new IOException("Host shared contract " + id + " witness source differs from archive");
                    Files.deleteIfExists(witnessed);
                    copies.remove(witnessed);
                }
                archives.put(id, archive);
            }
            return new HostContractRuntimeIndex(SharedContractArtifacts.create(archives), copies);
        } catch (IOException | RuntimeException | Error failure) {
            for (Path copy : copies) {
                try { Files.deleteIfExists(copy); }
                catch (IOException cleanupFailure) { failure.addSuppressed(cleanupFailure); }
            }
            throw failure;
        }
    }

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
            } catch (java.net.URISyntaxException failure) {
                throw new IOException("Invalid host class resource " + resource, failure);
            }
        }
        return source(resource, id, copies);
    }

    private static Path source(URL metadata, String id, List<Path> copies) throws IOException {
        if ("file".equals(metadata.getProtocol())) {
            try {
                Path path = Path.of(metadata.toURI());
                String marker = "META-INF/maven/";
                int boundary = path.toString().lastIndexOf(marker);
                if (boundary < 0) {
                    throw new IOException("Unrecognized host contract metadata source " + metadata);
                }
                return Path.of(path.toString().substring(0, boundary));
            } catch (java.net.URISyntaxException failure) {
                throw new IOException("Invalid host contract metadata URL " + metadata, failure);
            }
        }
        var opened = metadata.openConnection();
        opened.setUseCaches(false);
        if (!(opened instanceof JarURLConnection connection)) {
            throw new IOException("Unsupported host contract source for " + id + ": " + metadata);
        }
        URL archive = connection.getJarFileURL();
        if ("file".equals(archive.getProtocol())) {
            try {
                return Path.of(archive.toURI());
            } catch (java.net.URISyntaxException failure) {
                throw new IOException("Invalid host archive " + archive, failure);
            }
        }
        if ("nested".equals(archive.getProtocol())) {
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
                Path copy = Files.createTempFile("pacos-host-contract-", ".jar");
                try (var input = jar.getInputStream(entry)) {
                    Files.copy(input, copy, StandardCopyOption.REPLACE_EXISTING);
                } catch (IOException failure) {
                    Files.deleteIfExists(copy);
                    throw failure;
                }
                copy.toFile().deleteOnExit();
                copies.add(copy);
                return copy;
            }
        }
        throw new IOException("Host contract archive is not a filesystem archive: " + archive);
    }

    SharedHostContractIndex index() {
        return index;
    }

    void close() throws IOException {
        IOException failure = null;
        for (Path copy : copies) {
            try { Files.deleteIfExists(copy); }
            catch (IOException cause) {
                if (failure == null) failure = cause;
                else failure.addSuppressed(cause);
            }
        }
        if (failure != null) throw failure;
    }
}
