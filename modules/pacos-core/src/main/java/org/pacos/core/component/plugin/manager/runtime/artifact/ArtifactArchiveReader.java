package org.pacos.core.component.plugin.manager.runtime.artifact;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.TreeSet;
import java.util.jar.Attributes;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.jar.Manifest;
import java.util.zip.ZipFile;

final class ArtifactArchiveReader {

    private static final String SERVICES = "META-INF/services/";
    private static final String VERSIONS = "META-INF/versions/";

    private ArtifactArchiveReader() { }

    static ArchiveContents read(Path source) throws IOException {
        if (Files.isDirectory(source)) {
            return readDirectory(source);
        }
        List<PluginArtifactIndex.ClassEntry> classes = new ArrayList<>();
        List<PluginArtifactIndex.ResourceEntry> resources = new ArrayList<>();
        List<PluginArtifactIndex.ServiceDescriptor> services = new ArrayList<>();
        List<PluginArtifactIndex.PackageMetadata> packages;
        try (JarFile jar = new JarFile(source.toFile(), true, ZipFile.OPEN_READ, Runtime.Version.parse("21"))) {
            Manifest manifest = jar.getManifest();
            jar.stream().filter(JarEntry::isDirectory).forEach(entry ->
                    resources.add(new PluginArtifactIndex.ResourceEntry(entry.getName(), source, entry.getName())));
            List<JarEntry> entries;
            try (var stream = jar.versionedStream()) {
                entries = stream.filter(entry -> !entry.isDirectory())
                        .sorted(Comparator.comparing(JarEntry::getName))
                        .toList();
            }
            TreeSet<String> packageNames = new TreeSet<>();
            for (JarEntry entry : entries) {
                String name = entry.getName();
                String realName = entry.getRealName();
                resources.add(new PluginArtifactIndex.ResourceEntry(name, source, realName));
                indexClass(source, name, realName, classes, packageNames);
                if (isServiceDescriptor(name)) {
                    services.add(serviceDescriptor(source, name, realName, readProviders(jar, entry)));
                }
            }
            packages = readPackageMetadata(source, manifest, packageNames);
        }
        return new ArchiveContents(List.copyOf(classes), List.copyOf(resources),
                List.copyOf(services), List.copyOf(packages));
    }

    private static ArchiveContents readDirectory(Path source) throws IOException {
        List<PluginArtifactIndex.ClassEntry> classes = new ArrayList<>();
        List<PluginArtifactIndex.ResourceEntry> resources = new ArrayList<>();
        List<PluginArtifactIndex.ServiceDescriptor> services = new ArrayList<>();
        TreeSet<String> packageNames = new TreeSet<>();
        try (var files = Files.walk(source)) {
            for (Path file : files.filter(Files::isRegularFile).sorted().toList()) {
                String name = source.relativize(file).toString().replace('\\', '/');
                resources.add(new PluginArtifactIndex.ResourceEntry(name, source, name));
                indexClass(source, name, name, classes, packageNames);
                if (isServiceDescriptor(name)) {
                    List<String> providers = new ArrayList<>();
                    for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
                        addProvider(providers, line);
                    }
                    services.add(serviceDescriptor(source, name, name, providers));
                }
            }
        }
        List<PluginArtifactIndex.PackageMetadata> packages = packageNames.stream()
                .map(name -> new PluginArtifactIndex.PackageMetadata(name, source, false,
                        null, null, null, null, null, null)).toList();
        return new ArchiveContents(List.copyOf(classes), List.copyOf(resources),
                List.copyOf(services), packages);
    }

    private static void indexClass(Path source, String name, String realName,
                                   List<PluginArtifactIndex.ClassEntry> classes, TreeSet<String> packageNames) {
        if (!isClass(name, realName)) {
            return;
        }
        String binaryName = name.substring(0, name.length() - ".class".length()).replace('/', '.');
        classes.add(new PluginArtifactIndex.ClassEntry(binaryName, source, realName));
        int separator = name.lastIndexOf('/');
        if (separator > 0) {
            packageNames.add(name.substring(0, separator).replace('/', '.'));
        }
    }

    private static boolean isServiceDescriptor(String name) {
        return name.startsWith(SERVICES) && name.length() > SERVICES.length();
    }

    private static PluginArtifactIndex.ServiceDescriptor serviceDescriptor(
            Path source, String name, String realName, List<String> providers) {
        return new PluginArtifactIndex.ServiceDescriptor(name.substring(SERVICES.length()), source, realName, providers);
    }

    private static List<PluginArtifactIndex.PackageMetadata> readPackageMetadata(
            Path source, Manifest manifest, TreeSet<String> packageNames) {
        List<PluginArtifactIndex.PackageMetadata> packages = new ArrayList<>();
        if (manifest != null) {
            for (String section : manifest.getEntries().keySet()) {
                if (section.endsWith("/")) {
                    packageNames.add(section.substring(0, section.length() - 1).replace('/', '.'));
                }
            }
        }
        for (String packageName : packageNames) {
            String section = packageName.replace('.', '/') + "/";
            Attributes main = manifest == null ? null : manifest.getMainAttributes();
            Attributes own = manifest == null ? null : manifest.getAttributes(section);
            packages.add(new PluginArtifactIndex.PackageMetadata(packageName, source,
                    Boolean.parseBoolean(attribute(own, main, Attributes.Name.SEALED)),
                    attribute(own, main, Attributes.Name.SPECIFICATION_TITLE),
                    attribute(own, main, Attributes.Name.SPECIFICATION_VERSION),
                    attribute(own, main, Attributes.Name.SPECIFICATION_VENDOR),
                    attribute(own, main, Attributes.Name.IMPLEMENTATION_TITLE),
                    attribute(own, main, Attributes.Name.IMPLEMENTATION_VERSION),
                    attribute(own, main, Attributes.Name.IMPLEMENTATION_VENDOR)));
        }
        return packages;
    }

    private static boolean isClass(String name, String realName) {
        return name.endsWith(".class") && !name.equals("module-info.class")
                && !name.startsWith(VERSIONS) && !realName.equals("module-info.class")
                && !realName.matches("META-INF/versions/\\d+/module-info\\.class");
    }

    private static String attribute(Attributes own, Attributes main, Attributes.Name key) {
        String value = own == null ? null : own.getValue(key);
        if (value != null) {
            return value;
        }
        return main == null ? null : main.getValue(key);
    }

    private static List<String> readProviders(JarFile jar, JarEntry entry) throws IOException {
        List<String> providers = new ArrayList<>();
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(jar.getInputStream(entry), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                addProvider(providers, line);
            }
        }
        return List.copyOf(providers);
    }

    private static void addProvider(List<String> providers, String line) {
        String provider = line.split("#", 2)[0].trim();
        if (!provider.isEmpty()) {
            providers.add(provider);
        }
    }

    record ArchiveContents(List<PluginArtifactIndex.ClassEntry> classes,
                           List<PluginArtifactIndex.ResourceEntry> resources,
                           List<PluginArtifactIndex.ServiceDescriptor> services,
                           List<PluginArtifactIndex.PackageMetadata> packages) { }
}
