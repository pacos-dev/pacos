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
import java.util.Properties;
import java.util.jar.JarFile;

import org.pacos.core.component.plugin.manager.runtime.artifact.SharedContractArtifacts;
import org.pacos.core.component.plugin.manager.runtime.artifact.SharedHostContractIndex;

/** Resolves contract archives from the running platform class loader, including nested Boot libraries. */
final class HostContractRuntimeIndex {

    private final SharedHostContractIndex index;
    private final Map<String, String> versions;
    private final HostContractVersionPolicy versionPolicy = new ExactGavHostContractVersionPolicy();

    private HostContractRuntimeIndex(SharedHostContractIndex index, Map<String, String> versions) {
        this.index = index;
        this.versions = Map.copyOf(versions);
    }

    static HostContractRuntimeIndex create(ClassLoader loader) throws IOException {
        Map<String, Path> archives = new LinkedHashMap<>();
        Map<String, String> versions = new LinkedHashMap<>();
        List<Path> copies = new ArrayList<>();
        try {
            for (String id : SharedContractArtifacts.IDS) {
                String[] parts = id.split(":", 2);
                String metadata = "META-INF/maven/" + parts[0] + "/" + parts[1] + "/pom.properties";
                URL resource = loader.getResource(metadata);
                Path witnessed = witnessedSource(loader, id, copies);
                if (witnessed != null && Files.isDirectory(witnessed)) {
                    Path buildMetadata = witnessed.resolveSibling("maven-archiver").resolve("pom.properties");
                    if (!witnessed.getFileName().toString().equals("classes")
                            || !Files.isRegularFile(buildMetadata)) {
                        throw new IOException("Cannot verify development host contract " + id + " at " + witnessed);
                    }
                    Properties properties = new Properties();
                    try (var input = Files.newInputStream(buildMetadata)) {
                        properties.load(input);
                    }
                    verifyCoordinates(properties, parts, buildMetadata.toString());
                    String version = properties.getProperty("version");
                    if (version == null || version.isBlank()) {
                        throw new IOException("Missing development host version for " + id);
                    }
                    versions.put(id, version);
                    archives.put(id, witnessed);
                    continue;
                }
                if (resource == null) {
                    if (id.equals("org.hibernate.orm:hibernate-core")) {
                        Path hibernate = sourceOfClass(loader, "org/hibernate/Session.class", id, copies);
                        try (JarFile jar = new JarFile(hibernate.toFile())) {
                            var attributes = jar.getManifest().getMainAttributes();
                            if (!"org.hibernate.orm.core".equals(attributes.getValue("Bundle-SymbolicName"))) {
                                throw new IOException("Unverified Hibernate host contract at " + hibernate);
                            }
                            String version = attributes.getValue("Bundle-Version");
                            if (version == null || version.isBlank()) {
                                throw new IOException("Missing Hibernate host contract version at " + hibernate);
                            }
                            versions.put(id, version);
                            archives.put(id, hibernate);
                        }
                        continue;
                    }
                    throw new IOException("Missing host shared contract " + id + " (" + metadata + ")");
                }
                Properties properties = new Properties();
                try (var input = resource.openStream()) {
                    properties.load(input);
                }
                verifyCoordinates(properties, parts, resource.toString());
                String version = properties.getProperty("version");
                if (version == null || version.isBlank()) {
                    throw new IOException("Missing host version for shared contract " + id);
                }
                versions.put(id, version);
                Path archive = source(resource, id, copies);
                if (witnessed != null && !archive.equals(witnessed)) {
                    throw new IOException("Host shared contract " + id + " metadata source differs from loaded class");
                }
                archives.put(id, archive);
            }
            return new HostContractRuntimeIndex(SharedContractArtifacts.create(archives), versions);
        } catch (IOException | RuntimeException | Error failure) {
            for (Path copy : copies) {
                try {
                    Files.deleteIfExists(copy);
                } catch (IOException cleanupFailure) {
                    failure.addSuppressed(cleanupFailure);
                }
            }
            throw failure;
        }
    }

    private static void verifyCoordinates(Properties properties, String[] parts, String source) throws IOException {
        if (!parts[0].equals(properties.getProperty("groupId"))
                || !parts[1].equals(properties.getProperty("artifactId"))) {
            throw new IOException("Host shared contract metadata does not match "
                    + parts[0] + ":" + parts[1] + " at " + source);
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

    private static Path sourceOfClass(ClassLoader loader, String name, String id, List<Path> copies) throws IOException {
        URL resource = loader.getResource(name);
        if (resource == null) {
            throw new IOException("Missing host shared contract class " + name);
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

    void requireContracts(PluginClasspathDescriptor descriptor) throws IOException {
        for (String gav : descriptor.sharedContracts()) {
            String[] parts = gav.split(":", 3);
            String id = parts[0] + ":" + parts[1];
            String available = versions.get(id);
            if (available == null) {
                throw new IOException("Missing host shared contract " + gav);
            }
            if (!versionPolicy.compatible(gav, id + ":" + available)) {
                throw new IOException("Incompatible host shared contract " + gav + "; available " + id + ":" + available);
            }
        }
    }

}
