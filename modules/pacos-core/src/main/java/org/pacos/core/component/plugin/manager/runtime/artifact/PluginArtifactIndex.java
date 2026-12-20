package org.pacos.core.component.plugin.manager.runtime.artifact;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** An immutable effective view of the ordered archives belonging to one plugin activation. */
public final class PluginArtifactIndex {

    private final Map<String, ClassEntry> classes;
    private final Map<String, List<ResourceEntry>> resources;
    private final Map<String, List<ServiceDescriptor>> services;
    private final Map<String, List<PackageMetadata>> packages;
    private final Map<String, List<ClassEntry>> collisions;

    private PluginArtifactIndex(Map<String, ClassEntry> classes,
                                Map<String, List<ResourceEntry>> resources,
                                Map<String, List<ServiceDescriptor>> services,
                                Map<String, List<PackageMetadata>> packages,
                                Map<String, List<ClassEntry>> collisions) {
        this.classes = Collections.unmodifiableMap(new LinkedHashMap<>(classes));
        this.resources = immutableLists(resources);
        this.services = immutableLists(services);
        this.packages = immutableLists(packages);
        this.collisions = immutableLists(collisions);
    }

    public static PluginArtifactIndex create(List<Path> orderedArchives) throws IOException {
        List<Path> sources = List.copyOf(orderedArchives);
        if (sources.isEmpty()) {
            throw new IllegalArgumentException("At least the outer plugin JAR is required");
        }
        Map<String, ClassEntry> classes = new LinkedHashMap<>();
        Map<String, List<ResourceEntry>> resources = new LinkedHashMap<>();
        Map<String, List<ServiceDescriptor>> services = new LinkedHashMap<>();
        Map<String, List<PackageMetadata>> packages = new LinkedHashMap<>();
        Map<String, List<ClassEntry>> occurrences = new LinkedHashMap<>();
        for (Path source : sources) {
            ArtifactArchiveReader.ArchiveContents contents = ArtifactArchiveReader.read(source);
            contents.classes().forEach(entry -> {
                classes.putIfAbsent(entry.binaryName(), entry);
                occurrences.computeIfAbsent(entry.binaryName(), ignored -> new ArrayList<>()).add(entry);
            });
            contents.resources().forEach(entry -> resources.computeIfAbsent(entry.name(), ignored -> new ArrayList<>()).add(entry));
            contents.services().forEach(entry -> services.computeIfAbsent(entry.service(), ignored -> new ArrayList<>()).add(entry));
            contents.packages().forEach(entry -> packages.computeIfAbsent(entry.packageName(), ignored -> new ArrayList<>()).add(entry));
        }
        Map<String, List<ClassEntry>> collisions = new LinkedHashMap<>();
        occurrences.forEach((name, entries) -> {
            if (entries.size() > 1) {
                collisions.put(name, entries);
            }
        });
        return new PluginArtifactIndex(classes, resources, services, packages, collisions);
    }

    private static <T> Map<String, List<T>> immutableLists(Map<String, List<T>> source) {
        Map<String, List<T>> copy = new LinkedHashMap<>();
        source.forEach((key, value) -> copy.put(key, List.copyOf(value)));
        return Collections.unmodifiableMap(copy);
    }

    public Map<String, ClassEntry> classes() { return classes; }
    public Map<String, List<ResourceEntry>> resources() { return resources; }
    public Map<String, List<ServiceDescriptor>> services() { return services; }
    public Map<String, List<PackageMetadata>> packages() { return packages; }
    public Map<String, List<ClassEntry>> collisions() { return collisions; }

    public record ClassEntry(String binaryName, Path source, String effectiveEntry) { }
    public record ResourceEntry(String name, Path source, String effectiveEntry) { }
    public record ServiceDescriptor(String service, Path source, String effectiveEntry, List<String> providers) {
        public ServiceDescriptor { providers = List.copyOf(providers); }
    }
    public record PackageMetadata(String packageName, Path source, boolean sealed,
                                  String specificationTitle, String specificationVersion, String specificationVendor,
                                  String implementationTitle, String implementationVersion, String implementationVendor) { }
}
